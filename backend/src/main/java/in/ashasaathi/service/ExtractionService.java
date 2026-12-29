package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.dto.Draft;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Validated gatekeeper between Sarvam-105B and Draft.
 *
 * Key invariant fixed in v5:
 * When an ASHA speaks about a NEWBORN/CHILD of an already-registered mother
 * (e.g., "Neha Sharma ne bete Vivaan ko janm diya"), VoiceParser's regex may initially
 * match Neha's ID as beneficiaryId. This gatekeeper cleanly moves Neha into motherId/motherName
 * and preserves the baby's actual name ("Vivaan") as a new separate NEWBORN/CHILD record.
 */
@Service
public class ExtractionService {

    private static final double LOW_CONFIDENCE = 0.65;
    private static final Set<String> ALLOWED_INTENTS = Set.of(
            "ANC", "HBNC", "HBYC", "TB", "FP", "NCD", "IMMUNIZATION", "REGISTER", "OTHER");
    private static final Set<String> ALLOWED_TYPES = Set.of("PREGNANT", "POSTNATAL", "NEWBORN", "CHILD", "ADULT");
    private static final Set<String> ALLOWED_GENDERS = Set.of("F", "M", "OTHER");
    private static final Set<String> ALLOWED_DELIVERY = Set.of("FACILITY", "HOME");
    private static final Set<String> MOTHER_ELIGIBLE_TYPES = Set.of("PREGNANT", "POSTNATAL", "ADULT");

    private final SarvamAssist sarvam;

    public ExtractionService(SarvamAssist sarvam) {
        this.sarvam = sarvam;
    }

    public boolean sarvamAvailable() { return sarvam.enabled(); }
    public String sarvamStatus() { return sarvam.status(); }

    public void enhance(Draft d, boolean forceSarvam, List<Beneficiary> roster) {
        if (!sarvam.enabled()) return;
        if (!forceSarvam && d.confidence >= LOW_CONFIDENCE) return;

        Optional<ObjectNode> result = sarvam.extract(d.rawText, d.language, roster);
        if (result.isEmpty()) {
            d.notes.add("Sarvam-105B did not return structured JSON; showing deterministic rules output.");
            return;
        }
        applyExtractedJson(d, result.get(), forceSarvam, roster);
    }

    /** Testable merge step enforcing schema allow-lists, bounds, and mother/newborn detachment. */
    public void applyExtractedJson(Draft d, ObjectNode j, boolean forceSarvam, List<Beneficiary> roster) {
        if (d == null || j == null) return;
        Map<Long, Beneficiary> byId = new HashMap<>();
        if (roster != null) {
            for (Beneficiary b : roster) if (b.id != null) byId.put(b.id, b);
        }

        boolean usedAny = false;

        // 1. Intent & beneficiaryType
        if (j.hasNonNull("intent")) {
            String intent = j.get("intent").asText("").trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_INTENTS.contains(intent) && ("UNKNOWN".equals(d.intent) || "OTHER".equals(d.intent) || forceSarvam)) {
                d.intent = intent;
                d.fieldSource.put("intent", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("beneficiaryType")) {
            String bt = j.get("beneficiaryType").asText("").trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_TYPES.contains(bt)) {
                d.beneficiaryType = bt;
                usedAny = true;
            }
        }

        // 2. Mother link FIRST — before deciding whether beneficiaryId was accidentally set to the mother
        if (j.hasNonNull("motherId")) {
            long mId = j.get("motherId").asLong(-1);
            Beneficiary mom = byId.get(mId);
            if (mom != null && MOTHER_ELIGIBLE_TYPES.contains(mom.type)) {
                d.motherId = mom.id;
                d.motherName = mom.name;
                d.fieldSource.put("motherName", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("motherName")) {
            String mName = j.get("motherName").asText("").trim();
            if (!mName.isBlank()) {
                d.motherName = mName;
                d.fieldSource.put("motherName", "sarvam");
                usedAny = true;
            }
        }

        boolean isChildContext = "NEWBORN".equals(d.beneficiaryType) || "CHILD".equals(d.beneficiaryType)
                || "HBNC".equals(d.intent) || "HBYC".equals(d.intent);

        // CRITICAL FIX: If VoiceParser matched the MOTHER as beneficiaryId during a baby/child visit,
        // detach beneficiaryId right now so the baby's actual name (e.g., "Vivaan") is preserved!
        if (isChildContext && d.beneficiaryId != null) {
            Beneficiary currentMatch = byId.get(d.beneficiaryId);
            if (currentMatch != null && MOTHER_ELIGIBLE_TYPES.contains(currentMatch.type)) {
                if (d.motherId == null) d.motherId = currentMatch.id;
                if (d.motherName == null || d.motherName.isBlank()) d.motherName = currentMatch.name;
                d.beneficiaryId = null;
                d.beneficiaryName = null;
                d.isNewBeneficiary = true;
                d.matchedBy = "detached-from-mother";
            }
        }

        String llmExtractedName = j.hasNonNull("beneficiaryName") ? j.get("beneficiaryName").asText("").trim() : "";

        // 3. Match existing beneficiary ID ONLY if verified in DB, compatible with child/adult context,
        //    AND the matched person's given name is genuinely supported by the spoken utterance / llmName!
        //    Prevents Sarvam-105B from hijacking a new person (e.g., "Priyanka" from Sitapur) to an
        //    unrelated existing resident (e.g., "Pooja Devi" #7 from Sitapur).
        if (j.hasNonNull("matchedBeneficiaryId")) {
            long mid = j.get("matchedBeneficiaryId").asLong(-1);
            Beneficiary matched = byId.get(mid);
            boolean compatible = matched != null && (
                    !isChildContext || "NEWBORN".equals(matched.type) || "CHILD".equals(matched.type));
            boolean nameSupported = matched != null && isBeneficiarySupportedByUtterance(matched.name, llmExtractedName, d.rawText);
            if (compatible && nameSupported) {
                d.beneficiaryId = matched.id;
                d.beneficiaryName = matched.name;
                d.beneficiaryType = matched.type;
                d.isNewBeneficiary = false;
                d.matchedBy = "sarvam-db-match";
                d.fieldSource.put("beneficiaryName", "sarvam");
                usedAny = true;
            }
        }

        // 4. Beneficiary Name — accept Sarvam-105B's clean full name ONLY if supported by rawText
        //    (blocks LLM hallucinations copying an unrelated DB roster name like "पूजा देवी" when "प्रियंका" was spoken!)
        if (!llmExtractedName.isBlank()) {
            boolean llmNameGrounded = isNameGroundedInRawText(llmExtractedName, d.rawText, isChildContext);
            boolean nameCollidesWithMother = isChildContext && d.motherName != null && d.beneficiaryName != null
                    && VisitService.normalizeName(d.beneficiaryName).equals(VisitService.normalizeName(d.motherName));
            boolean allowOverride = llmNameGrounded && (
                    d.beneficiaryName == null
                    || nameCollidesWithMother
                    || "best-guess".equals(d.matchedBy)
                    || "new-from-sentence".equals(d.matchedBy)
                    || "detached-from-mother".equals(d.matchedBy)
                    || (forceSarvam && d.beneficiaryId == null));

            if (allowOverride) {
                d.beneficiaryName = llmExtractedName;
                if (d.beneficiaryId == null) {
                    d.isNewBeneficiary = true;
                    d.matchedBy = "sarvam-new";
                }
                d.notes.removeIf(n -> n.contains("list mein nahi hai") || n.startsWith("Naam pakka nahi hai"));
                d.fieldSource.put("beneficiaryName", "sarvam");
                usedAny = true;
            }
        }

        // 5. Demographics
        if (j.hasNonNull("village")) {
            String v = j.get("village").asText("").trim();
            if (!v.isBlank() && (d.village == null || d.village.isBlank())) {
                d.village = v;
                d.fieldSource.put("village", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("gender")) {
            String g = j.get("gender").asText("").trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_GENDERS.contains(g) && d.gender == null) {
                d.gender = g;
                d.fieldSource.put("gender", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("age")) {
            int a = j.get("age").asInt(-1);
            if (a >= 0 && a <= 110 && d.age == null) {
                d.age = a;
                d.fieldSource.put("age", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("mobile")) {
            String mob = j.get("mobile").asText("").replaceAll("[^0-9]", "");
            if (mob.length() == 10 && d.mobile == null) {
                d.mobile = mob;
                d.fieldSource.put("mobile", "sarvam");
                usedAny = true;
            }
        }
        if (j.hasNonNull("deliveryPlace")) {
            String dp = j.get("deliveryPlace").asText("").trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_DELIVERY.contains(dp) && d.deliveryPlace == null) {
                d.deliveryPlace = dp;
                usedAny = true;
            }
        }
        if (j.hasNonNull("motherSeparateNote")) {
            String note = j.get("motherSeparateNote").asText("").trim();
            if (!note.isBlank()) {
                d.motherSeparateNote = note;
                d.notes.add("Mother note kept separate from baby record: " + note);
                usedAny = true;
            }
        }
        if (j.hasNonNull("otherComplaint")) {
            String other = j.get("otherComplaint").asText("").trim();
            if (!other.isBlank()) {
                String entry = "Other complaint captured: " + other;
                if (!d.notes.contains(entry)) d.notes.add(entry);
                usedAny = true;
            }
        }

        // 6. Vitals (fill nulls only — never overwrite deterministic values)
        usedAny |= fillInt(d, j, "pregnancyMonth");
        usedAny |= fillInt(d, j, "scheduleDay");
        usedAny |= fillInt(d, j, "bpSys");
        usedAny |= fillInt(d, j, "bpDia");
        usedAny |= fillDouble(d, j, "tempF");
        usedAny |= fillDouble(d, j, "weightKg");
        usedAny |= fillDouble(d, j, "hb");
        usedAny |= fillDouble(d, j, "sugar");

        // 7. Allow-listed symptom & action codes
        usedAny |= mergeCodes(d.symptoms, j.path("symptoms"), VoiceParser.knownSymptomCodes());
        usedAny |= mergeCodes(d.actions, j.path("actions"), VoiceParser.knownActionCodes());

        if (usedAny) {
            d.sarvamUsed = true;
            d.confidence = Math.min(0.95, Math.max(d.confidence, 0.74) + 0.12);
            d.questions.removeIf(q -> q.startsWith("Kiska record") && d.beneficiaryName != null);
            d.questions.removeIf(q -> q.startsWith("Naam \"") && d.beneficiaryName != null);
            d.questions.removeIf(q -> q.startsWith("Yeh garbhvati") && !"UNKNOWN".equals(d.intent));
            d.questions.removeIf(q -> q.contains("mahine ka garbh") && d.pregnancyMonth != null);
            d.questions.removeIf(q -> q.contains("kitne din ka") && d.scheduleDay != null);
            d.questions.removeIf(q -> q.contains("BP kitna") && d.bpSys != null);
            d.questions.removeIf(q -> q.contains("vajan kitna") && d.weightKg != null);
            d.questions.removeIf(q -> q.contains("temperature kitna") && d.tempF != null);
        }
    }

    private boolean fillInt(Draft d, ObjectNode j, String field) {
        if (!j.hasNonNull(field)) return false;
        try {
            int value = j.get(field).asInt();
            boolean inRange = switch (field) {
                case "pregnancyMonth" -> value >= 1 && value <= 10;
                case "scheduleDay" -> value >= 0 && value <= 1825;
                case "bpSys" -> value >= 40 && value <= 300;
                case "bpDia" -> value >= 20 && value <= 200;
                default -> false;
            };
            if (!inRange) return false;
            switch (field) {
                case "pregnancyMonth" -> { if (d.pregnancyMonth == null && hasExplicitNumberCue(d.rawText)) { d.pregnancyMonth = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "scheduleDay" -> { if (d.scheduleDay == null) { d.scheduleDay = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "bpSys" -> { if (d.bpSys == null) { d.bpSys = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "bpDia" -> { if (d.bpDia == null) { d.bpDia = value; d.fieldSource.put(field, "sarvam"); return true; } }
                default -> { }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private boolean fillDouble(Draft d, ObjectNode j, String field) {
        if (!j.hasNonNull(field)) return false;
        try {
            double value = j.get(field).asDouble();
            if (!Double.isFinite(value)) return false;
            boolean inRange = switch (field) {
                case "tempF" -> value >= 90 && value <= 110;
                case "weightKg" -> value >= 0.5 && value <= 250;
                case "hb" -> value >= 1 && value <= 25;
                case "sugar" -> value >= 10 && value <= 1000;
                default -> false;
            };
            if (!inRange) return false;
            switch (field) {
                case "tempF" -> { if (d.tempF == null) { d.tempF = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "weightKg" -> { if (d.weightKg == null) { d.weightKg = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "hb" -> { if (d.hb == null) { d.hb = value; d.fieldSource.put(field, "sarvam"); return true; } }
                case "sugar" -> { if (d.sugar == null) { d.sugar = value; d.fieldSource.put(field, "sarvam"); return true; } }
                default -> { }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private boolean mergeCodes(List<String> target, JsonNode array, Set<String> allowed) {
        if (!array.isArray()) return false;
        boolean added = false;
        for (JsonNode code : array) {
            String c = code.asText();
            if (allowed.contains(c) && !target.contains(c)) {
                target.add(c);
                added = true;
            }
        }
        return added;
    }

    /**
     * Guards against LLM ID hallucinations: a DB beneficiary match is accepted ONLY if the
     * beneficiary's distinctive given (first) name actually appears in the worker's utterance
     * (with tight edit distance) or matches the LLM's own extracted beneficiaryName.
     */
    static boolean isBeneficiarySupportedByUtterance(String dbName, String llmName, String rawText) {
        String dbGiven = extractGivenName(dbName);
        if (dbGiven.isEmpty()) return false;

        // If LLM explicitly extracted a different person's name (e.g. "प्रियंका" vs "पूजा देवी"), reject the ID!
        String llmGiven = extractGivenName(llmName);
        if (!llmGiven.isEmpty() && !givenNamesMatch(dbGiven, llmGiven)) {
            return false;
        }

        // Verify the DB given name (or close phonetic variant) actually appears in rawText
        if (rawText == null || rawText.isBlank()) return !llmGiven.isEmpty() && givenNamesMatch(dbGiven, llmGiven);
        String normRaw = VisitService.normalizeName(rawText);
        for (String tok : normRaw.split(" ")) {
            String stem = Transliteration.stripNameSuffix(tok);
            if (stem.length() < 3 || VoiceParser.GENERIC_SURNAMES.contains(stem)) continue;
            if (givenNamesMatch(dbGiven, stem)) return true;
        }
        return false;
    }

    /**
     * Checks that an LLM-proposed beneficiaryName actually occurs in the worker's spoken/typed rawText
     * (or is "Baby of <Mother>" in a newborn/child visit where <Mother> occurs in rawText).
     */
    static boolean isNameGroundedInRawText(String candidateName, String rawText, boolean isChildContext) {
        if (candidateName == null || candidateName.isBlank()) return false;
        if (rawText == null || rawText.isBlank()) return true; // direct unit tests without rawText
        String normCand = VisitService.normalizeName(candidateName);
        if (isChildContext && normCand.startsWith("baby of ")) {
            String momPart = normCand.substring("baby of ".length()).trim();
            return isBeneficiarySupportedByUtterance(momPart, momPart, rawText);
        }
        String given = extractGivenName(candidateName);
        if (given.isEmpty()) return false;
        String normRaw = VisitService.normalizeName(rawText);
        for (String tok : normRaw.split(" ")) {
            String stem = Transliteration.stripNameSuffix(tok);
            if (stem.length() < 3 || VoiceParser.GENERIC_SURNAMES.contains(stem)) continue;
            if (givenNamesMatch(given, stem)) return true;
        }
        return false;
    }

    private static String extractGivenName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "";
        String norm = VisitService.normalizeName(fullName);
        for (String part : norm.split(" ")) {
            String stem = Transliteration.stripNameSuffix(part);
            if (stem.length() >= 3 && !VoiceParser.GENERIC_SURNAMES.contains(stem)) {
                return stem;
            }
        }
        return "";
    }

    private static boolean givenNamesMatch(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        if (a.charAt(0) != b.charAt(0)) return false;
        int tol = Math.min(a.length(), b.length()) <= 4 ? 0 : (Math.min(a.length(), b.length()) <= 6 ? 1 : 2);
        return VoiceParser.editDistance(a, b) <= tol;
    }

    private static boolean hasExplicitNumberCue(String rawText) {
        if (rawText == null || rawText.isBlank()) return false;
        String rom = Transliteration.romanise(rawText).toLowerCase(Locale.ROOT);
        if (rom.matches(".*\\d.*")) return true;
        String padded = " " + rom.replaceAll("[^a-z]", " ") + " ";
        for (String w : new String[]{
                " ek ", " do ", " teen ", " tin ", " char ", " chaar ", " panch ", " paanch ",
                " chhe ", " chha ", " saat ", " sat ", " aath ", " ath ", " nau ", " nav ", " das ",
                " pahla ", " pehla ", " dusra ", " teesra ", " tisra ", " chautha ", " panchva ", " chhatha ", " satva ", " athva ", " nauva ",
                " one ", " two ", " three ", " four ", " five ", " six ", " seven ", " eight ", " nine ", " ten ",
                " first ", " second ", " third ", " fourth ", " fifth ", " sixth ", " seventh ", " eighth ", " ninth "
        }) {
            if (padded.contains(w)) return true;
        }
        return false;
    }
}
