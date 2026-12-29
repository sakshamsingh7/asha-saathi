package in.ashasaathi.service;

import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.dto.Draft;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one spoken or typed sentence into fields.
 *
 * Runs on the server with no model and no API key. Every value it writes came
 * from a literal match in the sentence. When something is missing it asks a
 * question instead of guessing, which is the point: no silent mistakes.
 *
 * Devanagari is romanised first (see {@link Transliteration}), so "रीमा",
 * "Rima" and "Reema" all reach the same lexicon. Hindi, Marathi and Indian
 * English cues sit side by side in the maps below.
 */
@Service
public class VoiceParser {

    private static final Map<String, String[]> SYMPTOMS = new LinkedHashMap<>();
    private static final Map<String, String[]> ACTIONS = new LinkedHashMap<>();
    private static final Map<String, Integer> WORD_NUMBERS = new LinkedHashMap<>();

    /** Words that are never a person's name. Stored romanised. */
    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "aaj", "aja", "kal", "ghar", "ghara", "ghari", "gayi", "gaya", "gaye", "gai", "gele",
            "geli", "ke", "ki", "ka", "ko", "ne", "se", "hai", "tha", "thi", "the", "mein",
            "men", "me", "par", "aur", "aura", "aani", "bhi", "nahi", "nahin", "naya", "nayi",
            "hua", "huaa", "hui", "diya", "di", "kiya", "liya", "raha", "rahi", "ek", "do",
            "visit", "visited", "went", "house", "home", "today", "and", "was", "were", "with",
            "the", "for", "her", "his", "she", "met", "saw", "checked", "gave", "has", "have",
            "baby", "bacche", "bachche", "bachcha", "bala", "balaa", "balache", "mahine", "mahina",
            "mahinya", "month", "months", "din", "dina", "day", "days", "saal", "year",
            "bp", "weight", "vajan", "vajana", "temperature", "temp", "bukhar", "bukhara", "fever",
            "taap", "normal", "garbh", "garbha", "garodar", "garodara", "pregnant", "pregnancy",
            "registration", "rajistreshana", "record", "checkup", "jaanch", "janch", "iron", "hb",
            "goli", "golia", "kam", "theek", "thik", "sab", "saba", "koi", "problem", "complaint",
            "complaints", "delivery", "anc", "asha", "anm", "phc", "sujan", "sujana", "soojan", "suj", "peron", "pairon", "pairo", "high"
    ));

    /**
     * Common Indian surnames / honorifics that MUST NEVER match a beneficiary on their own.
     * Prevents "Anita Devi" or "Kavita Devi" from silently matching an existing "Pooja Devi".
     */
    static final Set<String> GENERIC_SURNAMES = Set.of(
            "devi", "debi", "kumari", "kumar", "kumara", "sharma", "sarma", "verma", "varma",
            "tiwari", "tivari", "yadav", "yadava", "singh", "sinha", "patel", "patela",
            "gupta", "mishra", "misra", "pandey", "pande", "dubey", "dube", "chauhan",
            "bai", "kaur", "begum", "begama", "bibi", "khatoon", "khatun", "bano",
            "khan", "khana", "ansari", "sheikh", "maurya", "prajapati", "sahu", "rawat",
            "thakur", "das", "pal", "saini", "jaiswal", "bhatt", "joshi", "nayak",
            "reddy", "nair", "baby", "bachcha", "shishu", "ji", "didi"
    );

    static {
        // --- maternal & general danger signs: brand-new v2 lexicon (Hindi, Hinglish, Marathi, English) ---
        SYMPTOMS.put("bleeding", new String[]{
                "khoon", "khun", "khuna", "rakt", "raktasrav", "raktasraav", "bleeding", "blood aa", "spotting", "khoon beh"
        });
        SYMPTOMS.put("severe_headache", new String[]{
                "sir me dard", "sir mein dard", "sar me dard", "sar mein dard",
                "sir dard", "sar dard", "sira darda", "tez sir dard", "tez sar dard",
                "headache", "doke dukh", "dokedukhi", "head pain", "matha dard", "mathe mein dard"
        });
        SYMPTOMS.put("blurred_vision", new String[]{
                "dhundhla", "dhundla", "dhundhala", "blur", "kam dikh", "disat nahi", "vision", "andhera chha", "aankhon ke aage"
        });
        SYMPTOMS.put("swelling", new String[]{
                "soojan", "sujan", "sujana", "soojana", "sooj ", "suj ", "sujaa", "soojaa",
                "peron me soojan", "pairon me soojan", "peron mein soojan", "pairon mein sujan",
                "pairo me sujan", "pairo me soojan", "pairo mein sujan", "pair suj", "pay suj",
                "chehre par sujan", "chehre pe soojan", "haath pair", "hath pair sujan",
                "swelling", "swollen", "edema", "oedema", "pair phool", "per phool", "phool gaye", "sujan aa"
        });
        SYMPTOMS.put("fits", new String[]{
                "daura", "daure", "jhatke", "jhatake", "mirgi", "fits", "convulsion", "seizure", "aakadi", "behosh", "behoshi"
        });
        SYMPTOMS.put("high_fever", new String[]{
                "high fever", "tez bukhar", "tej bukhar", "tej bukhara", "tez bukhara", "bukhar tez",
                "bahut bukhar", "zyada bukhar", "jyada bukhar", "bukhar hai", "bukhar aa",
                "bukhar", "bukhara", "fever", "taap aahe", "taap ", "jvar", "jwar", "badan garam"
        });
        SYMPTOMS.put("upper_abdomen_pain", new String[]{
                "pet ke upar dard", "pet mein tez dard", "pet me tez dard", "tez pet dard",
                "pet mein dard", "pet me dard", "pet dard", "pait me dard", "pait mein dard",
                "severe abdominal pain", "abdominal pain", "stomach pain", "epigastric",
                "potat dukh", "pot dukh"
        });
        SYMPTOMS.put("breathlessness", new String[]{
                "saans phool", "sans phool", "saans lene mein", "saans lene me", "saans nahi aa",
                "saans ki dikkat", "saans ki takleef", "saans ruk", "breathless", "shortness of breath",
                "dam phool", "shvas ghenyas", "dama lag"
        });
        SYMPTOMS.put("pallor", new String[]{
                "chehra pila", "chehra peela", "aankh pili", "aankh peeli", "haath pila", "sharir pila",
                "peelapan", "pilapan", "pandhuraka", "pale", "pallor", "khoon ki kami", "anaemia", "anemia"
        });
        SYMPTOMS.put("dizziness", new String[]{
                "chakkar", "chakar", "dizzy", "dizziness", "sar ghoom", "sir ghoom"
        });
        SYMPTOMS.put("reduced_movement", new String[]{
                "hilna band", "movement kam", "hal nahi", "reduced movement", "halachal", "bachcha hil nahi"
        });
        SYMPTOMS.put("foul_discharge", new String[]{
                "badbu", "badabu", "badboodar", "foul", "discharge", "pani ja", "paani aa raha",
                "paani chhoot", "pani chhoot", "water broke", "leaking fluid"
        });
        SYMPTOMS.put("persistent_vomiting", new String[]{
                "lagatar ulti", "baar baar ulti", "bar bar ulti", "bahut ulti", "tez ulti",
                "ulti ruk nahi", "severe vomiting", "persistent vomiting", "khoon ki ulti", "ulti ho rahi"
        });

        // --- newborn danger signs: MoHFW HBNC / IMNCI job aid ---
        SYMPTOMS.put("not_feeding", new String[]{
                "doodh nahi", "dudh nahi", "dudha pit nahi", "pi nahi raha", "pee nahi raha",
                "feed nahi", "not feeding", "not able to feed", "refusing feed"
        });
        SYMPTOMS.put("weak_cry", new String[]{
                "kamzor ro", "kamajora", "weak cry", "ro nahi raha", "radat nahi", "sust", "limp", "lethargic"
        });
        SYMPTOMS.put("fast_breathing", new String[]{
                "saans tez", "tez saans", "shvas jald", "fast breathing", "difficult breathing", "hanf", "pasli chal"
        });
        SYMPTOMS.put("yellow_palms_soles", new String[]{
                "peelapan", "pilapana", "pilia", "piliya", "peeliya", "kavil", "jaundice", "yellow", "peele"
        });
        SYMPTOMS.put("pus_skin", new String[]{"phunsi", "phunasi", "pustule", "daane", "rash", "pus"});
        SYMPTOMS.put("umbilicus_discharge", new String[]{
                "nabhi se paani", "nabhi se pani", "nabhi pak", "nabhi lal", "nabhi mein sujan",
                "nabhi me sujan", "nabhi se khoon", "nabhi se mawad", "naabhi se",
                "umbilicus discharge", "umbilical infection", "cord se", "cord pus", "cord red", "bemba pak"
        });
        SYMPTOMS.put("eye_discharge", new String[]{"aankh se paani", "aankh se pani", "eye discharge", "aankh pak", "aankh lal", "dola pak"});
        SYMPTOMS.put("convulsion", new String[]{"bachche ko daura", "convulsion", "aakadi ye"});
        SYMPTOMS.put("cold_to_touch", new String[]{
                "cold to touch", "badan thanda", "sharir thanda", "shareer thanda", "bachcha thanda",
                "baby thanda", "haath pair thande", "hath pair thande", "thanda pad", "gar thand", "anga thanda"
        });

        // --- TB presumptive symptoms: NTEP case definition ---
        SYMPTOMS.put("cough_2weeks", new String[]{
                "do hafte se khansi", "khansi do hafte", "lambi khansi", "persistent cough",
                "cough for two weeks", "khasi kai dinon se", "hafton se khasi", "2 hafte se khansi"
        });
        SYMPTOMS.put("haemoptysis", new String[]{
                "khoon ki khansi", "khoon wali khansi", "blood in cough", "khoon aata khansi",
                "blood in sputum", "balgam mein khoon"
        });
        SYMPTOMS.put("weight_loss", new String[]{"wazan kam", "vajan ghatla", "vajan kam ho raha", "weight loss", "vajan ghata"});
        SYMPTOMS.put("night_sweats", new String[]{"raat ko paseena", "raatri ghaam", "night sweats", "raat mein paseena"});
        SYMPTOMS.put("chest_pain", new String[]{
                "seene me dard", "seene mein dard", "sine me dard", "sine mein dard",
                "chati me dard", "chati mein dard", "chhati me dard", "chhati mein dard",
                "chhati dukh", "chest pain", "chest tightness", "seene mein jakdan", "seene me jakdan"
        });
        // --- Tier-3 catch-all urgency guardrail for any unmapped severe complaint ---
        SYMPTOMS.put("general_urgent_complaint", new String[]{
                "bahut tez dard", "asahniya dard", "tez dard ho raha", "tez dard hai",
                "tabiyat bahut kharab", "tabiyat kharab", "halat kharab", "halat gambhir",
                "emergency", "turant doctor", "hospital le jaana", "severe pain", "very sick",
                "critical condition", "kamar mein tez dard", "kamar me tez dard",
                "pair sunn", "haath sunn", "gale mein sujan", "gale me sujan"
        });

        // --- actions she reports doing ---
        ACTIONS.put("ifa_given", new String[]{"iron", "ifa", "lal goli", "lohachi goli", "folic"});
        ACTIONS.put("calcium_given", new String[]{"calcium", "kelshiyam", "kalshiyama"});
        ACTIONS.put("tt_given", new String[]{"tt ", "tetanus", "td injection", "titi"});
        ACTIONS.put("counselled", new String[]{"samjhaya", "samajavale", "salah", "counsel", "bataya", "sangitale", "advised"});
        ACTIONS.put("referred", new String[]{"refer", "bhej diya", "bheja", "pathavale", "aspataal", "hospital", "phc bhej", "dawakhana"});
        ACTIONS.put("escorted", new String[]{"le gayi", "sath gayi", "escort", "lekar gayi", "ghevun geli", "accompanied"});
        ACTIONS.put("weighed", new String[]{"vajan liya", "weight liya", "tola", "weighed", "vajana kele"});
        ACTIONS.put("bcg_checked", new String[]{"bcg", "teeka", "tika", "lasikaran", "vaccine", "immuni"});
        ACTIONS.put("breastfeeding_counselled", new String[]{"stanpan", "stanapana", "breastfeed", "doodh pila", "angavar"});
        ACTIONS.put("registered", new String[]{"rajistr", "registr", "panjikaran", "panjikarana", "nondani", "naam likha"});

        // --- family planning, from the FP counselling job aid ---
        ACTIONS.put("condom_given", new String[]{"condom", "nirodh"});
        ACTIONS.put("pills_given", new String[]{"chhaya goli", "pills di", "oral pill", "mala goli", "mala n"});
        ACTIONS.put("iucd_counselled", new String[]{"copper t", "iucd", "loop lagvaya"});
        ACTIONS.put("injectable_given", new String[]{"antara", "injectable", "injection diya"});
        ACTIONS.put("sterilization_counselled", new String[]{"nasbandi", "sterilization", "tubectomy", "vasectomy", "nalbandi"});
        ACTIONS.put("fp_counselled", new String[]{"pariwar niyojan", "family planning samjhaya", "family planning counsel", "kutumb niyojan"});

        // --- immunization given today ---
        ACTIONS.put("dose_given", new String[]{"teeka laga", "teeka lag gaya", "tika lag gaya", "teeka diya", "teeka ho gaya", "tika ho gaya",
                "teeka hona", "teeka lagwana", "teeka lagana", "tika hona", "tika lagwana", "vaccine diya", "vaccine lag",
                "lasikaran kiya", "bcg diya", "bcg lag", "opv diya", "opv lag", "penta diya", "penta lag", "dose diya", "vaccination done"});

        String[] hi = {"shunya", "ek", "do", "teen", "tin", "char", "paanch", "panch", "pach",
                "chhe", "chah", "sahaa", "saat", "sata", "aath", "atha", "nau", "nava", "das", "daha",
                "gyarah", "barah", "bara"};
        int[] hiVals = {0, 1, 2, 3, 3, 4, 5, 5, 5, 6, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 12, 12};
        for (int i = 0; i < hi.length && i < hiVals.length; i++) WORD_NUMBERS.put(hi[i], hiVals[i]);
        String[] en = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        for (int i = 0; i < en.length; i++) WORD_NUMBERS.put(en[i], i + 1);
    }

    /** The only symptom codes the rules engine understands. Sarvam LLM output is filtered against this. */
    public static Set<String> knownSymptomCodes() {
        return SYMPTOMS.keySet();
    }

    /** The only action codes used for claim tallying. Sarvam LLM output is filtered against this. */
    public static Set<String> knownActionCodes() {
        return ACTIONS.keySet();
    }

    public Draft parse(String text, String language, List<Beneficiary> known) {
        Draft d = new Draft();
        d.rawText = text == null ? "" : text.trim();
        d.language = language == null ? "hi-IN" : language;

        String t = normalise(d.rawText);
        d.heard = t;
        if (t.isEmpty()) {
            d.questions.add("Kuch sunai nahi diya. Dobara boliye ya likhiye.");
            return d;
        }

        String confirmation = detectConfirmation(t);
        if (confirmation != null) {
            d.intent = confirmation;
            d.confidence = 0.95;
            return d;
        }

        t = splitHistorical(d, t);

        d.intent = detectIntent(t);
        matchName(d, t, known);
        readVitals(d, t);
        readSymptoms(d, t);
        readActions(d, t);
        inferIntentFromEvidence(d, t);
        score(d);
        askForGaps(d);
        markFieldSources(d);
        return d;
    }

    private static final String[] HISTORICAL_MARKERS = {
            "pichhli baar", "pichhli bar", "pichli baar", "pichhle baar", "last time",
            "pehle ki jaanch", "purani jaanch", "last visit mein", "pichhle visit mein", "pehle wali baar"
    };

    /**
     * Pulls out anything said about a PAST visit so it never lands in a
     * current vital -- "pichhli baar wajan 2.4 kilo tha" must not become
     * today's weight. The matched segment is removed from the text handed
     * to readVitals/readSymptoms and is instead summarised into
     * {@code d.historicalNotes}, kept for context only.
     */
    private String splitHistorical(Draft d, String t) {
        int markerStart = -1;
        String matchedMarker = null;
        for (String marker : HISTORICAL_MARKERS) {
            int i = t.indexOf(marker);
            if (i >= 0 && (markerStart == -1 || i < markerStart)) {
                markerStart = i;
                matchedMarker = marker;
            }
        }
        if (markerStart < 0) return t;

        int segmentEnd = t.length();
        for (String boundary : new String[]{" lekin", " par ", " magar", ", lekin", ", par", ", magar"}) {
            int b = t.indexOf(boundary, markerStart + matchedMarker.length());
            if (b >= 0 && b < segmentEnd) segmentEnd = b;
        }

        String historicalSegment = t.substring(markerStart, segmentEnd);
        String note = describeHistorical(historicalSegment);
        if (note != null) d.historicalNotes.add(note);

        return (t.substring(0, markerStart) + " " + t.substring(segmentEnd)).replaceAll("\\s+", " ").trim();
    }

    private String describeHistorical(String segment) {
        List<String> parts = new ArrayList<>();
        Double histWt = extractWeightKg(segment);
        if (histWt != null) parts.add("vajan " + histWt + " kilo");
        Matcher bp = Pattern.compile("(\\d{2,3})\\s*(?:/|by|bata|bai|baay|-|var)\\s*(\\d{2,3})").matcher(segment);
        if (bp.find()) parts.add("BP " + bp.group(1) + "/" + bp.group(2));
        Double histTemp = extractTempF(segment);
        if (histTemp != null) parts.add("temperature " + histTemp + "F");
        Matcher hbM = Pattern.compile("(?:hb|haemoglobin|hemoglobin)\\D{0,10}(\\d{1,2}(?:\\.\\d)?)").matcher(segment);
        if (hbM.find()) parts.add("Hb " + hbM.group(1));
        if (parts.isEmpty()) return null;
        return "Pichhli baar ki baat: " + String.join(", ", parts) + " (yeh current record mein nahi gaya).";
    }

    /** Tags every field the rules actually found, so the confirm screen can show "extracted" vs "AI-filled" vs "corrected". */
    private void markFieldSources(Draft d) {
        if (d.beneficiaryName != null) d.fieldSource.putIfAbsent("beneficiaryName", "rules");
        if (d.pregnancyMonth != null) d.fieldSource.putIfAbsent("pregnancyMonth", "rules");
        if (d.scheduleDay != null) d.fieldSource.putIfAbsent("scheduleDay", "rules");
        if (d.bpSys != null) d.fieldSource.putIfAbsent("bpSys", "rules");
        if (d.bpDia != null) d.fieldSource.putIfAbsent("bpDia", "rules");
        if (d.tempF != null) d.fieldSource.putIfAbsent("tempF", "rules");
        if (d.weightKg != null) d.fieldSource.putIfAbsent("weightKg", "rules");
        if (d.hb != null) d.fieldSource.putIfAbsent("hb", "rules");
        if (d.sugar != null) d.fieldSource.putIfAbsent("sugar", "rules");
    }

    /**
     * Applies a spoken correction to an already-open draft instead of starting
     * a second, nameless visit. Unlike the Sarvam LLM gap-filler, a correction is
     * allowed to OVERWRITE a field -- she just said the earlier value is wrong.
     * Every change is logged in {@code notes} and tagged "correction" in
     * {@code fieldSource}, never applied silently.
     */
    public Draft applyCorrection(Draft existing, String correctionText, List<Beneficiary> known) {
        String t = normalise(correctionText);
        existing.rawText = existing.rawText + " | correction: " + correctionText;
        existing.heard = (existing.heard == null ? "" : existing.heard) + " | " + t;

        Matcher nameFix = Pattern.compile("naam\\s+[a-z]+\\s*,?\\s*nahi,?\\s+([a-z]+)\\s+hai").matcher(t);
        if (nameFix.find()) {
            String corrected = capitalise(nameFix.group(1));
            existing.beneficiaryName = corrected;
            existing.beneficiaryId = null;
            for (Beneficiary b : known) {
                if (b.name != null && editDistance(normalise(b.name).replace(" ", ""),
                        corrected.toLowerCase(Locale.ROOT)) <= 1) {
                    existing.beneficiaryId = b.id;
                    existing.beneficiaryName = b.name;
                    break;
                }
            }
            existing.fieldSource.put("beneficiaryName", "correction");
            existing.notes.add("Naam \"" + corrected + "\" mein badla gaya.");
        }

        Matcher dayFix = Pattern.compile("(\\d{1,2})\\s*din ka\\s*,?\\s*nahi,?\\s*(\\d{1,2})\\s*din ka").matcher(t);
        if (dayFix.find()) {
            existing.scheduleDay = Integer.parseInt(dayFix.group(2));
            existing.fieldSource.put("scheduleDay", "correction");
            existing.notes.add("Umar " + dayFix.group(2) + " din mein badli gayi.");
        }

        Matcher bp = Pattern.compile("(?:bp|b\\.p|blood pressure|bipi)\\D{0,12}(\\d{2,3})\\s*(?:/|by|bata|bai|baay|-|var)\\s*(\\d{2,3})").matcher(t);
        if (bp.find()) {
            existing.bpSys = Integer.parseInt(bp.group(1));
            existing.bpDia = Integer.parseInt(bp.group(2));
            existing.fieldSource.put("bpSys", "correction");
            existing.fieldSource.put("bpDia", "correction");
            existing.notes.add("BP " + existing.bpSys + "/" + existing.bpDia + " mein badla gaya.");
        }

        Double corrWt = extractWeightKg(t);
        if (corrWt != null) {
            existing.weightKg = corrWt;
            existing.fieldSource.put("weightKg", "correction");
            existing.notes.add("Vajan " + existing.weightKg + " kilo mein badla gaya.");
        }

        Double corrTemp = extractTempF(t);
        if (corrTemp != null) {
            existing.tempF = corrTemp;
            existing.fieldSource.put("tempF", "correction");
            existing.notes.add("Temperature " + corrTemp + "°F mein badla gaya.");
        }

        Matcher sugar = Pattern.compile("(?:sugar|blood sugar|madhumeh|rbs|fbs)\\D{0,10}(\\d{2,3})").matcher(t);
        if (sugar.find()) {
            existing.sugar = Double.parseDouble(sugar.group(1));
            existing.fieldSource.put("sugar", "correction");
            existing.notes.add("Blood sugar badla gaya.");
        }

        existing.edited = true;
        existing.questions.clear();
        askForGaps(existing);
        return existing;
    }

    /** Lowercase, romanise Devanagari, normalise separators. */
    String normalise(String raw) {
        String romanised = Transliteration.romanise(raw);
        return romanised.toLowerCase(Locale.ROOT)
                .replaceAll("[,;!?\u0964]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static final String[] YES_WORDS = {
            "haan", "han", "ha", "hoy", "hoya", "sahi", "sahee", "thik", "theek", "barobar",
            "yes", "correct", "right", "ok", "okay", "save", "accha", "achha", "bilkul"
    };
    private static final String[] NO_WORDS = {
            "nahi", "nahin", "na", "nako", "galat", "galti", "chuk", "no", "wrong", "cancel",
            "hatao", "hata", "rahne", "nope"
    };

    /**
     * The read-back ends with a question, so she answers it out loud. A short
     * yes or no is that answer, not a visit note. Anything longer than a few
     * words is treated as a real sentence, so "sab theek hai" inside a note
     * still records normally.
     */
    private String detectConfirmation(String t) {
        String[] words = t.split(" ");
        if (words.length > 4) return null;
        if (t.matches(".*\\d.*")) return null;

        boolean yes = false, no = false;
        for (String w : words) {
            String clean = w.replaceAll("[^a-z]", "");
            if (clean.isEmpty()) continue;
            for (String n : NO_WORDS) if (clean.equals(n)) no = true;
            for (String y : YES_WORDS) if (clean.equals(y)) yes = true;
        }
        if (no) return "CONFIRM_NO";      // "nahi sahi hai" means no
        if (yes) return "CONFIRM_YES";
        return null;
    }

    private String detectIntent(String t) {
        if (containsAny(t, "kitna", "kitne", "kiti", "kaun", "kon", "kiske", "kab ", "kadhi",
                "how many", "who ", "batao", "bata do", "sanga"))
            return "QUERY";
        if (containsAny(t, "rajistr", "registr", "panjikaran", "panjikarana", "nondani",
                "nayi garbh", "naya naam", "ptk positive", "new registration"))
            return "REGISTER";
        if (containsAny(t, "garbh", "garva", "garv ", "garab", "garbha", "garbhavati", "garbhvati",
                "garodar", "pregnan", "anc", "pet se", "divas gele"))
            return "ANC";
        if (containsAny(t, "navjat", "navajata", "newborn", "nabhi", "din ka bachcha",
                "divasache bala", "delivery hui", "paida", "stanpan"))
            return "HBNC";
        if (containsAny(t, "mahine ka bachcha", "young child", "hbyc", "upri aahar",
                "complementary", "mahinyache bala"))
            return "HBYC";
        if (containsAny(t, "khansi", "khasi", "cough", "balgam", "sputum", " tb ", "kshay rog", "tb ka"))
            return "TB";
        if (containsAny(t, "pariwar niyojan", "family planning", "nasbandi", "copper t", "iucd",
                "injectable", "antara", "chhaya goli", "kutumb niyojan", "condom di"))
            return "FP";
        if (containsAny(t, "sugar", "madhumeh", "diabetes", "cbac", "ncd screening", "blood sugar"))
            return "NCD";
        // "teeka" / "tika" on its own is kept as a strong, near-unambiguous
        // cue (not just "teeka laga"/"teeka diya"), because real sentences
        // phrase it many ways: "teeka hona hai", "teeka lagwana hai", "teeka
        // lagana hai aaj", "tika lagvana hai". Checking the bare word only
        // here, after ANC/HBNC/HBYC/TB/FP/NCD have already had first claim,
        // is safe -- none of those use "teeka" as a cue.
        if (containsAny(t, "teeka", "tika", "immunization", "lasikaran", "vaccine"))
            return "IMMUNIZATION";
        return "UNKNOWN";
    }

    /**
     * Name resolution in three passes: the list, the sentence shape, then a
     * last-resort candidate. It always offers something for her to confirm,
     * because an empty name field is the one thing she cannot correct quickly.
     */
    private void matchName(Draft d, String t, List<Beneficiary> known) {
        String[] rawTokens = t.split(" ");
        List<String> tokens = new ArrayList<>();
        for (String tok : rawTokens) {
            String clean = tok.replaceAll("[^a-z0-9.]", "");
            if (!clean.isEmpty()) tokens.add(clean);
        }

        // Pass 1: someone already on her list.
        Beneficiary best = null;
        int bestScore = Integer.MAX_VALUE;
        String bestToken = null;

        for (Beneficiary b : known) {
            if (b.name == null) continue;
            String[] parts = normalise(b.name).split(" ");
            String givenName = "";
            for (String p : parts) {
                if (p.length() >= 3 && !GENERIC_SURNAMES.contains(p)) {
                    givenName = p;
                    break;
                }
            }
            if (givenName.isEmpty()) continue;

            for (String tok : tokens) {
                String stem = Transliteration.stripNameSuffix(tok);
                if (stem.length() < 3 || STOPWORDS.contains(stem) || GENERIC_SURNAMES.contains(stem)) continue;
                if (stem.charAt(0) != givenName.charAt(0)) continue;
                int dist = editDistance(stem, givenName);
                // Tight on purpose: match ONLY on the person's distinctive given name
                // (never on shared surnames like "Devi", "Sharma", "Verma", "Kumar").
                int tolerance = givenName.length() <= 4 ? 0
                        : givenName.length() <= 6 ? 1 : 2;
                if (dist <= tolerance && dist < bestScore) {
                    bestScore = dist;
                    best = b;
                    bestToken = tok;
                }
            }
        }

        if (best != null) {
            d.beneficiaryId = best.id;
            d.beneficiaryName = best.name;
            d.matchedBy = bestScore == 0 ? "exact" : "sounds-like";
            if (bestScore > 0) {
                d.notes.add("Suna \"" + bestToken + "\", list mein " + best.name + " mila. Galat ho to badliye.");
            }
            if ("PREGNANT".equals(best.type) && "UNKNOWN".equals(d.intent)) d.intent = "ANC";
            if ("NEWBORN".equals(best.type) && "UNKNOWN".equals(d.intent)) d.intent = "HBNC";
            if ("CHILD".equals(best.type) && "UNKNOWN".equals(d.intent)) d.intent = "HBYC";
            return;
        }

        // Pass 2: the shape of the sentence, across all three languages.
        // The ke-ghar pattern tries two-word capture first (first+last name),
        // strips a leading stopword if present ("aaj rekha" → "Rekha"),
        // then falls back to single-word capture for the remaining patterns.

        // Pattern A0: "<Village> ki/ke/ka <FirstName [LastName]> ka/ki/ke/ko/ne"
        // Handles "Sitapur ki Priyanka ka naya garbh panjikaran..." without mistaking the village for the name!
        Matcher villageAndName = Pattern.compile(
                "([a-z]{3,})\\s+(?:ki|ke|ka)\\s+([a-z]{3,})(?:\\s+([a-z]{3,}))?\\s+(?:ka|ki|ke|ko|ne)\\b"
        ).matcher(t);
        if (villageAndName.find()) {
            String maybeVillage = Transliteration.stripNameSuffix(villageAndName.group(1));
            String first = Transliteration.stripNameSuffix(villageAndName.group(2));
            String second = villageAndName.group(3) == null ? null : Transliteration.stripNameSuffix(villageAndName.group(3));
            if (!STOPWORDS.contains(first) && !isLexiconWord(first) && first.length() >= 3) {
                String full = first;
                if (second != null && !STOPWORDS.contains(second) && !isLexiconWord(second) && second.length() >= 3) {
                    full = first + " " + second;
                }
                if ((d.village == null || d.village.isBlank()) && !STOPWORDS.contains(maybeVillage) && !isLexiconWord(maybeVillage)) {
                    d.village = capitalise(maybeVillage);
                }
                acceptNewName(d, full, "new-from-sentence");
                return;
            }
        }

        // Pattern A: TWO words before "ke ghar/ghara" (handles full names)
        Matcher twoWord = Pattern.compile(
                "([a-z]{3,})\\s+([a-z]{3,})\\s+(?:ke ghar|ka ghar|ki ghar|ghara)"
        ).matcher(t);
        if (twoWord.find()) {
            String g1 = twoWord.group(1), g2 = twoWord.group(2);
            // If the first word is a stop-word ("aaj rekha ke ghar") keep only second.
            String candidate = STOPWORDS.contains(g1) ? g2 : (g1 + " " + g2);
            candidate = candidate.trim();
            if (!STOPWORDS.contains(candidate.split(" ")[0]) && candidate.length() >= 3) {
                acceptNewName(d, candidate, "new-from-sentence");
                return;
            }
        }

        String[] cues = {
                "([a-z]{3,})\\s+(?:ke ghar|ka ghar|ki ghar|ghara)",
                "([a-z]{3,})(?:chya|cya|cha|chi)\\s+(?:ghar|ghari)",
                "([a-z]{3,})\\s+(?:ki delivery|ko dekha|ki jaanch|ki janch|ko goli)",
                "(?:visited|met|saw|checked)\\s+([a-z]{3,})",
                "(?:went to)\\s+([a-z]{3,})",
                "([a-z]{3,})'s\\s+(?:house|home|checkup|baby)",
                "(?:naam|name|nav)\\s+(?:hai\\s+|is\\s+)?([a-z]{3,})"
        };
        for (String cue : cues) {
            Matcher m = Pattern.compile(cue).matcher(t);
            if (m.find()) {
                String candidate = Transliteration.stripNameSuffix(m.group(1));
                if (!STOPWORDS.contains(candidate) && candidate.length() >= 3) {
                    acceptNewName(d, candidate, "new-from-sentence");
                    return;
                }
            }
        }

        // Pass 3: the first word that cannot be anything but a name.
        for (String tok : tokens) {
            String stem = Transliteration.stripNameSuffix(tok);
            if (stem.length() < 3 || STOPWORDS.contains(stem)) continue;
            if (stem.matches(".*\\d.*")) continue;
            if (isLexiconWord(stem)) continue;
            acceptNewName(d, stem, "best-guess");
            d.notes.add("Naam pakka nahi hai. Jaanch kar lijiye.");
            return;
        }
    }

    private void acceptNewName(Draft d, String candidate, String how) {
        d.beneficiaryName = capitalise(candidate);
        d.matchedBy = how;
        d.notes.add("\"" + d.beneficiaryName + "\" list mein nahi hai. Confirm karne par naya record banega.");
    }

    /** Guards pass 3 from picking a symptom or action word as a name. */
    private boolean isLexiconWord(String token) {
        for (String[] cues : SYMPTOMS.values()) {
            for (String cue : cues) {
                String c = cue.trim();
                if (c.length() >= 3 && (c.startsWith(token) || token.startsWith(c))) return true;
            }
        }
        for (String[] cues : ACTIONS.values()) {
            for (String cue : cues) {
                String c = cue.trim();
                if (c.length() >= 3 && (c.startsWith(token) || token.startsWith(c))) return true;
            }
        }
        return WORD_NUMBERS.containsKey(token);
    }

    private void readVitals(Draft d, String t) {
        // "bata" is how "बता" (tell/dictate) romanises, and it is the word the
        // mic-help text itself suggests ("BP 150 bata 100"), so it must be here.
        Matcher bp = Pattern.compile("(?:bp|b\\.p|blood pressure|bipi)\\D{0,12}(\\d{2,3})\\s*(?:/|by|bata|bai|baay|-|\\\\|var)\\s*(\\d{2,3})").matcher(t);
        if (bp.find()) {
            d.bpSys = Integer.parseInt(bp.group(1));
            d.bpDia = Integer.parseInt(bp.group(2));
        } else {
            Matcher bare = Pattern.compile("(?<!\\d)(\\d{2,3})\\s*/\\s*(\\d{2,3})(?!\\d)").matcher(t);
            if (bare.find()) {
                int s = Integer.parseInt(bare.group(1)), dia = Integer.parseInt(bare.group(2));
                if (s >= 70 && s <= 250 && dia >= 40 && dia <= 160) {
                    d.bpSys = s;
                    d.bpDia = dia;
                    d.notes.add("\"" + s + "/" + dia + "\" ko BP maana gaya.");
                }
            }
        }
        // "BP 150 by 100" often arrives as one run of digits: "bipi 150100".
        if (d.bpSys == null) {
            Matcher glued = Pattern.compile("(?:bp|bipi|b\\.p|blood pressure)\\D{0,10}(\\d{4,7})").matcher(t);
            if (glued.find()) {
                String digits = glued.group(1);
                if (digits.length() == 6) {
                    int s6 = Integer.parseInt(digits.substring(0, 3));
                    int d6 = Integer.parseInt(digits.substring(3));
                    if (s6 >= 70 && s6 <= 250 && d6 >= 40 && d6 <= 160) {
                        d.bpSys = s6;
                        d.bpDia = d6;
                        d.notes.add("BP ek saath \"" + digits + "\" suna, use " + s6 + "/" + d6
                                + " maana gaya. Jaanch lijiye.");
                    }
                }
                if (d.bpSys == null) {
                    d.notes.add("BP \"" + digits + "\" samajh nahi aaya, isliye khali chhoda hai.");
                    d.questions.add("BP ke do number alag alag boliye, jaise \"BP 150 bata 100\".");
                }
            }
        }

        if (d.bpSys != null && d.bpDia != null && d.bpSys < d.bpDia) {
            int swap = d.bpSys;
            d.bpSys = d.bpDia;
            d.bpDia = swap;
            d.notes.add("BP ke do number ulte lage, seedha kar diya. Jaanch lijiye.");
        }

        Double parsedTemp = extractTempF(t);
        if (parsedTemp != null) {
            d.tempF = parsedTemp;
        }

        Double parsedWt = extractWeightKg(t);
        if (parsedWt != null) d.weightKg = parsedWt;

        Matcher hb = Pattern.compile("(?:hb|haemoglobin|hemoglobin|echabi)\\D{0,10}(\\d{1,2}(?:\\.\\d)?)").matcher(t);
        if (hb.find()) {
            double v = Double.parseDouble(hb.group(1));
            if (v > 2 && v < 20) d.hb = v;
        }

        Matcher sugar = Pattern.compile("(?:sugar|blood sugar|madhumeh|rbs|fbs)\\D{0,10}(\\d{2,3})").matcher(t);
        if (sugar.find()) {
            double v = Double.parseDouble(sugar.group(1));
            if (v > 40 && v < 600) d.sugar = v;
        }

        // Variants are what the speech engine returns, not what she said:
        // "mahine" comes back as "matha", "mahina", "maheene" often enough to matter.
        String monthUnits = "mahinyanchi|mahinyache|mahinyan|mahinya|mahine|mahina|maheene|mahiney"
                + "|matha|mathe|months|month|maha";
        Integer months = numberBefore(t, monthUnits);
        if (months != null && months >= 1 && months <= 10
                && !containsAny(t, "bachcha", "bacche", "bachche", "child", "baby", "bala", "beta", "beti", "shishu")
                && containsAny(t, "garbh", "garva", "garv", "garab", "garodar", "pregnan", "pet se", "mahina", "mahine", "month")) {
            d.pregnancyMonth = months;
        } else if (months != null && months >= 1 && months <= 24
                && containsAny(t, "bachcha", "bacche", "bachche", "child", "baby", "bala")) {
            d.scheduleDay = months * 30;
            d.notes.add(months + " mahine ka bachcha - HBYC visit maana gaya.");
        }

        Integer days = numberBefore(t, "divasache|divasa|divas|dina|din|days|day");
        if (days != null && days >= 0 && days <= 60) d.scheduleDay = days;
    }

    /**
     * Dynamically parses any realistic spoken weight (newborn 0.5-15 kg or adult 20-250 kg):
     *   - "58 kg", "58.5 kilo", "2.9 kilogram", "104 kgs"
     *   - "2900 gram", "850 gm" -> converted to kg
     *   - "vajan 58", "weight is 62.5" (keyword followed by value even without repeating kg)
     */
    /**
     * Safely parses physiological body temperature (34.0-43.0 C -> F, or 93.0-109.0 F).
     * Never mistakes adjacent BP ("bukhar hai, BP 152/96") or weight ("bukhar aur vajan 58 kg")
     * for a body temperature.
     */
    public static Double extractTempF(String text) {
        if (text == null || text.isBlank()) return null;
        String cleaned = text
                .replaceAll("\\b\\d{2,3}\\s*(?:/|by|bata|bai|baay)\\s*\\d{2,3}\\b", " ")
                .replaceAll("(?<!\\d)\\d{1,3}(?:\\.\\d{1,3})?\\s*(?:kg|kgs|kilo|kilos|kilogram|kilograms|gram|grams|gm)\\b", " ")
                .replaceAll("(?:bp|blood pressure|vajan|wajan|wazan|weight|hb|haemoglobin|hemoglobin|sugar|blood sugar)\\D{0,8}\\d{1,3}(?:\\.\\d)?", " ");
        Matcher explicit = Pattern.compile("(?<!\\d)(\\d{2,3}(?:\\.\\d)?)\\s*(?:°?\\s*(?:f|c|fahrenheit|celsius|degree|digri))\\b").matcher(cleaned);
        if (explicit.find()) {
            double v = Double.parseDouble(explicit.group(1));
            if (v >= 34.0 && v <= 43.0) return Math.round((v * 9 / 5 + 32) * 10) / 10.0;
            if (v >= 93.0 && v <= 109.0) return v;
        }
        Matcher labeled = Pattern.compile("(?:bukhar|bukhara|temperature|temp|fever|taap|jvar)[^0-9,;\\.]{0,12}(?<!\\d)(\\d{2,3}(?:\\.\\d)?)(?!\\s*(?:/|kg|kilo|gram|gm|mmhg))").matcher(cleaned);
        if (labeled.find()) {
            double v = Double.parseDouble(labeled.group(1));
            if (v >= 34.0 && v <= 43.0) return Math.round((v * 9 / 5 + 32) * 10) / 10.0;
            if (v >= 93.0 && v <= 109.0) return v;
        }
        return null;
    }

    public static Double extractWeightKg(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher kg = Pattern.compile(
                "(?<!\\d)(\\d{1,3}(?:\\.\\d{1,3})?)\\s*(?:kg|kgs|kilo|kilos|kilogram|kilograms|k\\.g\\.?)(?!\\w)"
        ).matcher(text);
        if (kg.find()) {
            double v = Double.parseDouble(kg.group(1));
            if (v >= 0.5 && v <= 250.0) return v;
        }
        Matcher grams = Pattern.compile(
                "(?<!\\d)(\\d{3,4})\\s*(?:gram|grams|gm|gms|grama)(?!\\w)"
        ).matcher(text);
        if (grams.find()) {
            double v = Math.round((Double.parseDouble(grams.group(1)) / 1000.0) * 1000.0) / 1000.0;
            if (v >= 0.5 && v <= 15.0) return v;
        }
        Matcher labeled = Pattern.compile(
                "(?:weight|vajan|wajan|wazan|vajana)\\D{0,12}(?<!\\d)(\\d{1,3}(?:\\.\\d{1,3})?)(?!\\s*(?:gram|grams|gm|gms|grama))"
        ).matcher(text);
        if (labeled.find()) {
            double v = Double.parseDouble(labeled.group(1));
            if (v >= 0.5 && v <= 250.0) return v;
        }
        return null;
    }

    /** Finds "saat mahine", "7 mahine" and "sata mahinyanchi" alike. */
    private Integer numberBefore(String t, String unitPattern) {
        Matcher digit = Pattern.compile("(?<!\\d)(\\d{1,2})(?:va|van|wa|wan|th|nd|rd|st)?\\s*(?:" + unitPattern + ")").matcher(t);
        if (digit.find()) return Integer.parseInt(digit.group(1));
        Matcher word = Pattern.compile("([a-z]+)\\s*(?:" + unitPattern + ")").matcher(t);
        while (word.find()) {
            Integer v = WORD_NUMBERS.get(word.group(1));
            if (v != null) return v;
        }
        return null;
    }

    private static final String[] MOTHER_MARKERS = {"maa ko", "maa ki", "maa ne", "mother ko", "uski maa"};
    private static final String[] BABY_MARKERS = {"bachche ko", "bachche ki", "bacche ko", "baby ko", "uske bachche"};

    /**
     * Visiting a newborn often means talking about the mother in the same
     * breath ("doodh pee raha hai, lekin maa ko bukhar hai"). A flat keyword
     * scan cannot tell whose symptom that is, so when an explicit subject
     * marker sits right before the cue and names the OTHER person than the
     * current visit's intent, the symptom is kept as a note instead of being
     * folded into this beneficiary's record and the rules engine.
     */
    private String subjectNear(String t, int cueIndex) {
        String before = t.substring(Math.max(0, cueIndex - 22), cueIndex);
        for (String m : MOTHER_MARKERS) if (before.contains(m)) return "MOTHER";
        for (String m : BABY_MARKERS) if (before.contains(m)) return "BABY";
        return null;
    }

    private void readSymptoms(Draft d, String t) {
        for (Map.Entry<String, String[]> e : SYMPTOMS.entrySet()) {
            String code = e.getKey();
            String[] cues = e.getValue();
            if (!containsAny(t, cues) || d.symptoms.contains(code)) continue;
            if (negatedNear(t, cues)) continue;

            int idx = -1;
            for (String cue : cues) {
                int i = t.indexOf(cue.trim());
                if (i >= 0) { idx = i; break; }
            }
            String subject = idx >= 0 ? subjectNear(t, idx) : null;
            boolean mismatched = ("HBNC".equals(d.intent) && "MOTHER".equals(subject))
                    || ("ANC".equals(d.intent) && "BABY".equals(subject));

            if (mismatched) {
                String who = "MOTHER".equals(subject) ? "Maa ka lakshan" : "Bachche ka lakshan";
                d.notes.add(who + " (iss record mein nahi joda gaya, alag se darj kijiye): " + code.replace('_', ' '));
            } else {
                d.symptoms.add(code);
            }
        }
    }

    private void readActions(Draft d, String t) {
        for (Map.Entry<String, String[]> e : ACTIONS.entrySet()) {
            if (containsAny(t, e.getValue()) && !d.actions.contains(e.getKey())) d.actions.add(e.getKey());
        }
    }

    /**
     * A negation just before or after the cue cancels it -- "bukhar nahi hai"
     * is not a fever. The cue's own text is excluded from the search window,
     * because several cues are themselves negative phrases ("doodh nahi",
     * "pi nahi raha", "ro nahi raha" -- not feeding, not crying): the word
     * "nahi" there is the symptom, not a cancellation of it.
     */
    private static boolean negatedNear(String t, String[] cues) {
        for (String cue : cues) {
            String c = cue.trim();
            int i = t.indexOf(c);
            if (i < 0) continue;
            // Bound negation window strictly to the SAME clause so "bukhar nahi hai, lekin peron me soojan hai"
            // cancels fever WITHOUT cancelling swelling.
            int clauseStart = Math.max(0, i - 24);
            int clauseEnd = Math.min(t.length(), i + c.length() + 24);
            String before = t.substring(clauseStart, i);
            String after = t.substring(i + c.length(), clauseEnd);
            before = sliceAfterLastClauseBreak(before);
            after = sliceBeforeFirstClauseBreak(after);
            String context = " " + before + " " + after + " ";
            if (context.contains(" nahi") || context.contains(" nahin") || context.contains(" nast")
                    || context.contains(" no ") || context.contains(" not ") || context.contains(" without ")) {
                return true;
            }
        }
        return false;
    }

    private static String sliceAfterLastClauseBreak(String s) {
        String[] breaks = {",", ".", ";", " lekin ", " par ", " magar ", " aur ", " but ", " and "};
        int cut = 0;
        for (String br : breaks) {
            int idx = s.lastIndexOf(br);
            if (idx >= 0 && idx + br.length() > cut) cut = idx + br.length();
        }
        return s.substring(cut);
    }

    private static String sliceBeforeFirstClauseBreak(String s) {
        String[] breaks = {",", ".", ";", " lekin ", " par ", " magar ", " aur ", " but ", " and "};
        int cut = s.length();
        for (String br : breaks) {
            int idx = s.indexOf(br);
            if (idx >= 0 && idx < cut) cut = idx;
        }
        return s.substring(0, cut);
    }

    /**
     * Brand-new deterministic raw-text symptom safety scanner called by RulesEngine.
     * Guarantees danger signs like "high fever" or "peron me soojan" are NEVER lost even if
     * an LLM omits them from JSON. Respects clause-bounded negation and mother/baby separation.
     */
    public static List<String> scanRawTextSymptoms(String rawText, String intent, String beneficiaryType) {
        List<String> found = new ArrayList<>();
        if (rawText == null || rawText.isBlank()) return found;
        String rom = Transliteration.romanise(rawText)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[।]", ".")
                .replaceAll("[^a-z0-9.,;/\\- ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        boolean isChild = "HBNC".equals(intent) || "HBYC".equals(intent)
                || "NEWBORN".equals(beneficiaryType) || "CHILD".equals(beneficiaryType);
        boolean isMaternal = "ANC".equals(intent) || "PREGNANT".equals(beneficiaryType) || "POSTNATAL".equals(beneficiaryType);

        for (Map.Entry<String, String[]> e : SYMPTOMS.entrySet()) {
            String code = e.getKey();
            String[] cues = e.getValue();
            if (!containsAny(rom, cues)) continue;
            if (negatedNear(rom, cues)) continue;

            int idx = -1;
            for (String cue : cues) {
                int i = rom.indexOf(cue.trim());
                if (i >= 0) { idx = i; break; }
            }
            if (idx >= 0) {
                String before = rom.substring(Math.max(0, idx - 24), idx);
                boolean motherCue = containsAny(before, MOTHER_MARKERS);
                boolean babyCue = containsAny(before, BABY_MARKERS);
                if (isChild && motherCue) continue;
                if (isMaternal && babyCue) continue;
            }
            found.add(code);
        }
        return found;
    }

    private void inferIntentFromEvidence(Draft d, String t) {
        if (!"UNKNOWN".equals(d.intent)) return;
        if (d.pregnancyMonth != null || d.bpSys != null) d.intent = "ANC";
        else if (d.scheduleDay != null && d.scheduleDay <= 42) d.intent = "HBNC";
        else if (d.actions.contains("registered")) d.intent = "REGISTER";
        else if (containsAny(t, "ghar gayi", "ghari gele", "visit kiya", "visited", "dekha")) d.intent = "OTHER";
    }

    private void score(Draft d) {
        double c = 0.25;
        if (d.beneficiaryId != null) c += 0.25;
        else if (d.beneficiaryName != null) c += 0.10;
        if (!"UNKNOWN".equals(d.intent)) c += 0.20;
        if (d.bpSys != null) c += 0.10;
        if (d.tempF != null) c += 0.08;
        if (d.weightKg != null) c += 0.07;
        if (d.hb != null) c += 0.05;
        if (d.sugar != null) c += 0.05;
        if (!d.symptoms.isEmpty()) c += 0.08;
        if ("sounds-like".equals(d.matchedBy)) c -= 0.10;
        if ("best-guess".equals(d.matchedBy)) c -= 0.20;
        d.confidence = Math.max(0.1, Math.min(0.99, Math.round(c * 100) / 100.0));
    }

    /** The app asks. It never fills a blank on its own. */
    private void askForGaps(Draft d) {
        if (d.beneficiaryName == null)
            d.questions.add("Kiska record hai? Naam boliye ya likhiye.");
        else if ("best-guess".equals(d.matchedBy))
            d.questions.add("Naam \"" + d.beneficiaryName + "\" sahi hai?");
        if ("UNKNOWN".equals(d.intent))
            d.questions.add("Yeh garbhvati ka visit tha ya bachche ka?");
        if ("ANC".equals(d.intent)) {
            if (d.pregnancyMonth == null) d.questions.add("Kitne mahine ka garbh hai?");
            if (d.bpSys == null) d.questions.add("BP kitna tha? Na liya ho to khali chhod dijiye.");
        }
        if ("HBNC".equals(d.intent)) {
            if (d.scheduleDay == null) d.questions.add("Bachcha kitne din ka hai?");
            if (d.tempF == null) d.questions.add("Bachche ka temperature kitna tha?");
            if (d.weightKg == null) d.questions.add("Bachche ka vajan kitna hai?");
        }
        if ("TB".equals(d.intent) && d.symptoms.isEmpty()) {
            d.questions.add("Khansi kitne hafte se hai? Koi aur lakshan bhi hai kya?");
        }
        if ("NCD".equals(d.intent) && d.bpSys == null && d.sugar == null) {
            d.questions.add("BP ya blood sugar kitna tha?");
        }
    }

    private static boolean containsAny(String t, String... needles) {
        for (String n : needles) if (t.contains(n)) return true;
        return false;
    }

    /** Capitalises each word so "mina varma" → "Mina Varma". */
    private static String capitalise(String s) {
        if (s.isEmpty()) return s;
        String[] words = s.split(" ");
        StringBuilder out = new StringBuilder();
        for (String w : words) {
            if (!w.isEmpty()) {
                if (out.length() > 0) out.append(' ');
                out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return out.toString();
    }

    /** Levenshtein distance, used only for name matching. */
    static int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[b.length()];
    }
}
