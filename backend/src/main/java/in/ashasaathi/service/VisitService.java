package in.ashasaathi.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.AuditEntry;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.dto.Draft;
import in.ashasaathi.dto.Flag;
import in.ashasaathi.repo.AuditRepository;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class VisitService {

    private static final Set<String> MOTHER_TYPES = Set.of("PREGNANT", "POSTNATAL", "ADULT");
    private static final Set<String> NEWBORN_ONLY_SYMPTOMS = Set.of(
            "not_feeding", "weak_cry", "fast_breathing", "yellow_palms_soles",
            "pus_skin", "umbilicus_discharge", "cold_to_touch"
    );

    private static final Map<String, String> SYMPTOM_HI = Map.ofEntries(
            Map.entry("bleeding", "खून आना"),
            Map.entry("severe_headache", "तेज़ सिर दर्द"),
            Map.entry("blurred_vision", "धुंधला दिखना"),
            Map.entry("swelling", "सूजन"),
            Map.entry("fits", "दौरा"),
            Map.entry("high_fever", "तेज़ बुखार"),
            Map.entry("upper_abdomen_pain", "पेट के ऊपर तेज़ दर्द"),
            Map.entry("dizziness", "चक्कर आना"),
            Map.entry("reduced_movement", "बच्चे की हलचल कम होना"),
            Map.entry("foul_discharge", "बदबूदार पानी या स्राव"),
            Map.entry("breathlessness", "साँस फूलना"),
            Map.entry("pallor", "पीलापन"),
            Map.entry("not_feeding", "दूध नहीं पी रहा"),
            Map.entry("weak_cry", "कमज़ोर रोना"),
            Map.entry("fast_breathing", "तेज़ साँस"),
            Map.entry("yellow_palms_soles", "हथेली और तलवों में पीलापन"),
            Map.entry("pus_skin", "त्वचा पर फुंसी"),
            Map.entry("umbilicus_discharge", "नाभि से पानी"),
            Map.entry("cold_to_touch", "शरीर ठंडा पड़ना"),
            Map.entry("cough_2weeks", "दो हफ़्ते से खाँसी"),
            Map.entry("haemoptysis", "खून वाली खाँसी"),
            Map.entry("weight_loss", "वज़न कम होना"),
            Map.entry("night_sweats", "रात को पसीना"),
            Map.entry("chest_pain", "सीने में दर्द"),
            Map.entry("persistent_vomiting", "लगातार उल्टी"),
            Map.entry("general_urgent_complaint", "गंभीर तकलीफ़ (एएनएम जाँच)")
    );

    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;
    private final AuditRepository audit;
    private final RulesEngine rules;
    private final ObjectMapper mapper = new ObjectMapper();

    public VisitService(BeneficiaryRepository beneficiaries, VisitRepository visits,
                        AuditRepository audit, RulesEngine rules) {
        this.beneficiaries = beneficiaries;
        this.visits = visits;
        this.audit = audit;
        this.rules = rules;
    }

    public Draft preview(Draft d) {
        if (d.intent != null && d.intent.startsWith("CONFIRM")) return d;
        enforceMotherNewbornSeparation(d);
        resolvePreviewLinks(d);
        d.flags = rules.evaluate(d);
        d.readBack = readBack(d);
        d.readBackDevanagari = readBackDevanagari(d);
        return d;
    }

    private void resolvePreviewLinks(Draft d) {
        List<Beneficiary> all = beneficiaries.findAllByOrderByIdDesc();

        if (d.motherId == null && d.motherName != null && !d.motherName.isBlank()) {
            findBestByName(all, d.motherName, MOTHER_TYPES).ifPresent(m -> {
                d.motherId = m.id;
                d.motherName = m.name;
                if ((d.village == null || d.village.isBlank()) && m.village != null) d.village = m.village;
            });
        } else if (d.motherId != null) {
            all.stream().filter(b -> Objects.equals(b.id, d.motherId)).findFirst().ifPresent(m -> {
                d.motherName = m.name;
                if ((d.village == null || d.village.isBlank()) && m.village != null) d.village = m.village;
            });
        }

        if (d.beneficiaryId == null && d.beneficiaryName != null && !d.beneficiaryName.isBlank()) {
            Set<String> compat = ("NEWBORN".equals(d.beneficiaryType) || "CHILD".equals(d.beneficiaryType))
                    ? Set.of("NEWBORN", "CHILD")
                    : MOTHER_TYPES;
            findBestByName(all, d.beneficiaryName, compat).ifPresent(existing -> {
                boolean motherOk = d.motherId == null || existing.motherId == null || Objects.equals(existing.motherId, d.motherId);
                if (motherOk) {
                    d.beneficiaryId = existing.id;
                    d.beneficiaryName = existing.name;
                    d.beneficiaryType = existing.type;
                    if (existing.motherId != null && d.motherId == null) d.motherId = existing.motherId;
                    if ((d.village == null || d.village.isBlank()) && existing.village != null) d.village = existing.village;
                }
            });
        }
        d.isNewBeneficiary = (d.beneficiaryId == null);
    }

    public void enforceMotherNewbornSeparation(Draft d) {
        if (d == null) return;
        Beneficiary matched = (d.beneficiaryId != null)
                ? beneficiaries.findById(d.beneficiaryId).orElse(null)
                : null;

        if (matched != null && (d.beneficiaryType == null || d.beneficiaryType.isBlank())) {
            d.beneficiaryType = matched.type;
        } else if (d.beneficiaryType == null || d.beneficiaryType.isBlank()) {
            d.beneficiaryType = typeFromIntent(d.intent);
        }

        boolean isChildVisit = "HBNC".equals(d.intent) || "HBYC".equals(d.intent)
                || "NEWBORN".equals(d.beneficiaryType) || "CHILD".equals(d.beneficiaryType);

        if (isChildVisit && matched != null && MOTHER_TYPES.contains(matched.type)) {
            if (d.motherId == null) d.motherId = matched.id;
            if (d.motherName == null || d.motherName.isBlank()) d.motherName = matched.name;
            d.beneficiaryId = null;
            d.isNewBeneficiary = true;
            d.beneficiaryType = ("HBYC".equals(d.intent) || (d.scheduleDay != null && d.scheduleDay > 42)) ? "CHILD" : "NEWBORN";
            if (d.beneficiaryName == null || d.beneficiaryName.equalsIgnoreCase(matched.name)) {
                d.beneficiaryName = "Baby of " + matched.name;
            }
            addUniqueNote(d.notes, "Mother/Newborn separation: detached baby record from mother '" + matched.name + "' (linked via motherId).");
        }

        if ("ANC".equals(d.intent) && matched != null && ("NEWBORN".equals(matched.type) || "CHILD".equals(matched.type))) {
            d.beneficiaryId = null;
            d.isNewBeneficiary = true;
            d.beneficiaryType = "PREGNANT";
            addUniqueNote(d.notes, "Mother/Newborn separation: ANC visit detached from child record so maternal data stays separate.");
        }

        if (("NEWBORN".equals(d.beneficiaryType) || "CHILD".equals(d.beneficiaryType)) && d.pregnancyMonth != null) {
            d.pregnancyMonth = null;
            addUniqueNote(d.notes, "Mother/Newborn separation: pregnancyMonth excluded from child record.");
        }

        if ("PREGNANT".equals(d.beneficiaryType) && d.symptoms != null) {
            List<String> wrongSymptoms = d.symptoms.stream().filter(NEWBORN_ONLY_SYMPTOMS::contains).toList();
            if (!wrongSymptoms.isEmpty()) {
                d.symptoms.removeAll(wrongSymptoms);
                addUniqueNote(d.notes, "Mother/Newborn separation: newborn symptoms (" + String.join(", ", wrongSymptoms) + ") excluded from mother's ANC record.");
            }
        }
    }

    @Transactional
    public Visit confirm(Draft d) {
        enforceMotherNewbornSeparation(d);
        resolvePreviewLinks(d);

        Visit duplicate = findRecentDuplicate(d);
        if (duplicate != null) return duplicate;

        List<Flag> flags = rules.evaluate(d);
        LocalDate visitDate = (d.visitDate == null) ? LocalDate.now() : d.visitDate;
        boolean isNewbornVisit = "NEWBORN".equals(d.beneficiaryType) || "HBNC".equals(d.intent);

        // Step 1: Resolve or auto-create MOTHER record if this is a newborn/child visit
        Beneficiary mother = null;
        if (d.motherId != null) mother = beneficiaries.findById(d.motherId).orElse(null);
        if (mother == null && d.motherName != null && !d.motherName.isBlank()) {
            mother = findBestByName(beneficiaries.findAllByOrderByIdDesc(), d.motherName, MOTHER_TYPES).orElse(null);
            if (mother == null) {
                mother = new Beneficiary(d.motherName.trim(), isNewbornVisit ? "POSTNATAL" : "ADULT", d.village);
                mother.gender = "F";
                if (d.deliveryPlace != null) mother.deliveryPlace = d.deliveryPlace;
                if (d.scheduleDay != null && isNewbornVisit) mother.deliveryDate = visitDate.minusDays(d.scheduleDay);
                mother = beneficiaries.save(mother);
                audit.save(new AuditEntry("MOTHER_AUTO_REGISTERED", null,
                        "Mother '" + mother.name + "' (id=" + mother.id + ", " + mother.type + ") registered & linked"));
            }
        }

        // Lifecycle transition: PREGNANT -> POSTNATAL when a newborn is registered for this mother
        if (mother != null && isNewbornVisit) {
            boolean dirtyMother = false;
            if ("PREGNANT".equals(mother.type)) {
                mother.type = "POSTNATAL";
                dirtyMother = true;
                audit.save(new AuditEntry("MOTHER_DELIVERY_RECORDED", null,
                        mother.name + " transitioned PREGNANT -> POSTNATAL upon newborn registration"));
            }
            if (mother.deliveryDate == null && d.scheduleDay != null) {
                mother.deliveryDate = visitDate.minusDays(d.scheduleDay);
                dirtyMother = true;
            }
            if (mother.deliveryPlace == null && d.deliveryPlace != null) {
                mother.deliveryPlace = d.deliveryPlace;
                dirtyMother = true;
            }
            if (d.motherSeparateNote != null && !d.motherSeparateNote.isBlank()) {
                mother.householdNotes = (mother.householdNotes == null ? "" : mother.householdNotes + " | ")
                        + visitDate + ": " + d.motherSeparateNote;
                dirtyMother = true;
            }
            if (dirtyMother) {
                mother.updatedAt = LocalDateTime.now();
                beneficiaries.save(mother);
            }
        }

        // Step 2: Resolve or auto-create PRIMARY BENEFICIARY record
        Beneficiary b = null;
        if (d.beneficiaryId != null) b = beneficiaries.findById(d.beneficiaryId).orElse(null);
        if (b == null && d.beneficiaryName != null && !d.beneficiaryName.isBlank()) {
            String resolvedType = (d.beneficiaryType != null && !d.beneficiaryType.isBlank())
                    ? d.beneficiaryType
                    : typeFromIntent(d.intent);
            b = new Beneficiary(d.beneficiaryName.trim(), resolvedType, d.village);
            b.gender = d.gender != null ? d.gender : ("PREGNANT".equals(resolvedType) || "POSTNATAL".equals(resolvedType) ? "F" : null);
            b.age = d.age;
            b.mobile = d.mobile;
            if (mother != null && ("NEWBORN".equals(resolvedType) || "CHILD".equals(resolvedType))) {
                b.motherId = mother.id;
                if ((b.village == null || b.village.isBlank()) && mother.village != null) b.village = mother.village;
            }
            if ("NEWBORN".equals(resolvedType) || "CHILD".equals(resolvedType)) {
                if (d.scheduleDay != null) {
                    b.birthDate = visitDate.minusDays(d.scheduleDay);
                } else if ("NEWBORN".equals(resolvedType)) {
                    b.birthDate = visitDate;
                }
                if ("NEWBORN".equals(resolvedType) && b.birthDate != null) b.deliveryDate = b.birthDate;
            }
            if (d.deliveryPlace != null) b.deliveryPlace = d.deliveryPlace;
            if ("PREGNANT".equals(resolvedType) && d.pregnancyMonth != null) {
                b.lmp = visitDate.minusMonths(d.pregnancyMonth);
                b.edd = b.lmp.plusDays(280);
            }
            b = beneficiaries.save(b);
            audit.save(new AuditEntry("BENEFICIARY_REGISTERED", null,
                    b.name + " (" + b.type + ", id=" + b.id + ")"
                    + (b.motherId != null ? " linked to motherId=" + b.motherId : "")));
        } else if (b != null) {
            boolean changed = false;
            if ((b.village == null || b.village.isBlank()) && d.village != null && !d.village.isBlank()) { b.village = d.village; changed = true; }
            if (b.age == null && d.age != null) { b.age = d.age; changed = true; }
            if (b.gender == null && d.gender != null) { b.gender = d.gender; changed = true; }
            if (b.mobile == null && d.mobile != null) { b.mobile = d.mobile; changed = true; }
            if (b.motherId == null && mother != null && ("NEWBORN".equals(b.type) || "CHILD".equals(b.type))) {
                b.motherId = mother.id;
                changed = true;
            }
            if ("PREGNANT".equals(b.type) && b.lmp == null && d.pregnancyMonth != null) {
                b.lmp = visitDate.minusMonths(d.pregnancyMonth);
                b.edd = b.lmp.plusDays(280);
                changed = true;
            }
            if (("NEWBORN".equals(b.type) || "CHILD".equals(b.type)) && b.birthDate == null && d.scheduleDay != null) {
                b.birthDate = visitDate.minusDays(d.scheduleDay);
                changed = true;
            }
            if (changed) {
                b.updatedAt = LocalDateTime.now();
                b = beneficiaries.save(b);
            }
        }

        // Step 3: Persist Visit row
        Visit v = new Visit();
        v.beneficiaryId = b == null ? null : b.id;
        v.beneficiaryName = b == null ? d.beneficiaryName : b.name;
        v.kind = (d.intent == null || "UNKNOWN".equals(d.intent)) ? "OTHER" : d.intent;
        v.visitDate = visitDate;
        v.scheduleDay = d.scheduleDay;
        v.pregnancyMonth = ("NEWBORN".equals(d.beneficiaryType) || "CHILD".equals(d.beneficiaryType)) ? null : d.pregnancyMonth;
        v.bpSys = d.bpSys;
        v.bpDia = d.bpDia;
        v.weightKg = d.weightKg;
        v.tempF = d.tempF;
        v.hb = d.hb;
        v.sugar = d.sugar;
        v.symptoms = d.symptoms == null ? "" : String.join(",", d.symptoms);
        v.actions = d.actions == null ? "" : String.join(",", d.actions);
        v.rawText = d.rawText;
        v.language = d.language;
        v.edited = d.edited;
        v.severity = rules.worstSeverity(flags);
        v.referred = "RED".equals(v.severity) || (d.actions != null && d.actions.contains("referred"));
        v.incentiveCodes = String.join(",", claimCodes(d, v));
        try { v.flagsJson = mapper.writeValueAsString(flags); } catch (Exception e) { v.flagsJson = "[]"; }

        Visit saved = visits.save(v);

        if (b != null && "RED".equals(v.severity) && !b.highRisk) {
            b.highRisk = true;
            b.highRiskReason = flags.isEmpty() ? "Danger sign recorded" : flags.get(0).en;
            b.updatedAt = LocalDateTime.now();
            beneficiaries.save(b);
            audit.save(new AuditEntry("MARKED_HIGH_RISK", saved.id, b.name + ": " + b.highRiskReason));
        }

        audit.save(new AuditEntry(d.edited ? "VISIT_SAVED_AFTER_EDIT" : "VISIT_SAVED",
                saved.id, v.beneficiaryName + " | " + v.kind + " | heard: " + v.rawText));
        return saved;
    }

    @Transactional
    public boolean deleteVisit(Long visitId) {
        Optional<Visit> opt = visits.findById(visitId);
        if (opt.isEmpty()) return false;
        Visit v = opt.get();
        visits.deleteById(visitId);
        audit.save(new AuditEntry("VISIT_DELETED", visitId,
                "Deleted visit #" + visitId + " for " + v.beneficiaryName + " (" + v.kind + ", " + v.visitDate + ")"));
        return true;
    }

    private Optional<Beneficiary> findBestByName(List<Beneficiary> pool, String queryName, Set<String> allowedTypes) {
        if (pool == null || queryName == null || queryName.isBlank()) return Optional.empty();
        String normQ = normalizeName(queryName);
        if (normQ.length() < 2) return Optional.empty();

        for (Beneficiary b : pool) {
            if (!allowedTypes.contains(b.type) || b.name == null) continue;
            if (normalizeName(b.name).equals(normQ)) return Optional.of(b);
        }
        String qFirst = normQ.split(" ")[0];
        if (qFirst.length() >= 3) {
            List<Beneficiary> firstMatches = new ArrayList<>();
            for (Beneficiary b : pool) {
                if (!allowedTypes.contains(b.type) || b.name == null) continue;
                String bNorm = normalizeName(b.name);
                String bFirst = bNorm.split(" ")[0];
                if (bFirst.equals(qFirst) || bNorm.contains(normQ) || normQ.contains(bNorm)) {
                    firstMatches.add(b);
                }
            }
            if (firstMatches.size() == 1) return Optional.of(firstMatches.get(0));
        }
        return Optional.empty();
    }

    public static String normalizeName(String raw) {
        if (raw == null) return "";
        String rom = Transliteration.romanise(raw);
        return rom.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private Visit findRecentDuplicate(Draft d) {
        if (d.beneficiaryId == null || d.rawText == null) return null;
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(15);
        for (Visit v : visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(d.beneficiaryId)) {
            if (v.createdAt != null && v.createdAt.isAfter(cutoff)
                    && d.rawText.equals(v.rawText)
                    && (d.intent == null ? v.kind == null : d.intent.equals(v.kind))) {
                return v;
            }
        }
        return null;
    }

    public Visit markFollowUpComplete(Long beneficiaryId, String kind, String note) {
        Beneficiary b = beneficiaries.findById(beneficiaryId).orElse(null);
        Visit v = new Visit();
        v.beneficiaryId = beneficiaryId;
        v.beneficiaryName = b == null ? null : b.name;
        v.kind = (kind == null || kind.isBlank()) ? "OTHER" : kind;
        v.visitDate = LocalDate.now();
        v.rawText = "[follow-up marked complete] " + (note == null ? "" : note);
        v.severity = "NONE";
        if ("IMMUNIZATION".equals(v.kind)) {
            v.actions = "dose_given,bcg_checked";
            v.incentiveCodes = "IMMUNIZATION_DOSE";
        } else if ("HBNC".equals(v.kind)) {
            if (b != null && b.birthDate != null) {
                v.scheduleDay = (int) Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(b.birthDate, v.visitDate));
            }
            v.incentiveCodes = "HBNC_SET";
        } else if ("ANC".equals(v.kind)) {
            v.incentiveCodes = "ANC_VISIT";
        } else if ("HBYC".equals(v.kind)) {
            v.incentiveCodes = "HBYC_VISIT";
        } else if ("NCD".equals(v.kind)) {
            v.incentiveCodes = "NCD_SCREENING";
        }
        Visit saved = visits.save(v);
        audit.save(new AuditEntry("FOLLOWUP_MARKED_COMPLETE", saved.id,
                (b == null ? "Unknown" : b.name) + " | " + v.kind + " | " + (note == null ? "completed" : note)));
        return saved;
    }

    private List<String> claimCodes(Draft d, Visit v) {
        List<String> codes = new ArrayList<>();
        switch (d.intent == null ? "" : d.intent) {
            case "HBNC" -> codes.add("HBNC_SET");
            case "HBYC" -> codes.add("HBYC_VISIT");
            case "ANC" -> codes.add("ANC_VISIT");
            case "REGISTER" -> codes.add("REGISTRATION");
            case "IMMUNIZATION" -> codes.add("IMMUNIZATION_DOSE");
            case "FP" -> codes.add("FP_COUNSELLING");
            case "NCD" -> codes.add("NCD_SCREENING");
            case "TB" -> { if (v.referred) codes.add("TB_PRESUMPTIVE_REFERRAL"); }
            default -> { }
        }
        if (d.isNewBeneficiary && !codes.contains("REGISTRATION")) codes.add("REGISTRATION");
        if (v.referred) codes.add("REFERRAL");
        if ("RED".equals(v.severity) && "ANC".equals(d.intent)) codes.add("HRP_FOLLOWUP");
        if (d.actions != null && d.actions.contains("escorted")) codes.add("REFERRAL");
        return codes.stream().distinct().toList();
    }

    public static String typeFromIntent(String intent) {
        return switch (intent == null ? "" : intent) {
            case "HBNC" -> "NEWBORN";
            case "HBYC", "IMMUNIZATION" -> "CHILD";
            case "TB", "FP", "NCD" -> "ADULT";
            default -> "PREGNANT";
        };
    }

    public String readBack(Draft d) {
        StringBuilder s = new StringBuilder();
        s.append(d.beneficiaryName == null ? "Naam nahi mila" : d.beneficiaryName);
        if (d.motherName != null && !d.motherName.isBlank()) s.append(" (maa: ").append(d.motherName).append(")");
        s.append(", ").append(switch (d.intent == null ? "" : d.intent) {
            case "ANC" -> "garbhvati ka checkup";
            case "HBNC" -> "navjat shishu ki visit";
            case "HBYC" -> "chhote bachche ki visit";
            case "REGISTER" -> "nayi registration";
            case "TB" -> "TB lakshan ki jaanch";
            case "FP" -> "parivar niyojan";
            case "NCD" -> "sugar/BP screening";
            case "IMMUNIZATION" -> "teeka";
            default -> "visit";
        });
        if (d.pregnancyMonth != null) s.append(", ").append(d.pregnancyMonth).append(" mahine ka garbh");
        if (d.scheduleDay != null) s.append(", ").append(d.scheduleDay).append(" din");
        if (d.bpSys != null && d.bpDia != null) s.append(", BP ").append(d.bpSys).append(" bataa ").append(d.bpDia);
        if (d.tempF != null) s.append(", temperature ").append(d.tempF);
        if (d.weightKg != null) s.append(", vajan ").append(d.weightKg).append(" kilo");
        if (d.hb != null) s.append(", Hb ").append(d.hb);
        if (d.sugar != null) s.append(", sugar ").append(d.sugar);
        if (d.symptoms != null && !d.symptoms.isEmpty()) s.append(", lakshan: ").append(String.join(", ", d.symptoms));
        s.append(". Sahi hai?");
        return s.toString();
    }

    public String readBackDevanagari(Draft d) {
        StringBuilder s = new StringBuilder();
        s.append(d.beneficiaryName == null ? "नाम नहीं मिला" : d.beneficiaryName);
        if (d.motherName != null && !d.motherName.isBlank()) s.append(", माता ").append(d.motherName);
        s.append(" की ");
        s.append(switch (d.intent == null ? "" : d.intent) {
            case "ANC" -> "गर्भवती जाँच";
            case "HBNC" -> "नवजात शिशु की विज़िट";
            case "HBYC" -> "छोटे बच्चे की विज़िट";
            case "REGISTER" -> "नई रजिस्ट्रेशन";
            case "TB" -> "टीबी लक्षण जाँच";
            case "FP" -> "परिवार नियोजन विज़िट";
            case "NCD" -> "शुगर और बीपी जाँच";
            case "IMMUNIZATION" -> "टीकाकरण विज़िट";
            default -> "विज़िट";
        });
        if (d.isNewBeneficiary && d.beneficiaryName != null) s.append(" (नया रिकॉर्ड)");
        if (d.pregnancyMonth != null) s.append(", ").append(d.pregnancyMonth).append(" महीने का गर्भ");
        if (d.scheduleDay != null) s.append(", उम्र ").append(d.scheduleDay).append(" दिन");
        if (d.bpSys != null && d.bpDia != null) s.append(", ब्लड प्रेशर ").append(d.bpSys).append(" बटा ").append(d.bpDia);
        if (d.tempF != null) s.append(", तापमान ").append(d.tempF).append(" डिग्री");
        if (d.weightKg != null) s.append(", वज़न ").append(d.weightKg).append(" किलो");
        if (d.hb != null) s.append(", हीमोग्लोबिन ").append(d.hb);
        if (d.sugar != null) s.append(", ब्लड शुगर ").append(d.sugar);
        if (d.symptoms != null && !d.symptoms.isEmpty()) {
            List<String> hiSymptoms = d.symptoms.stream().map(c -> SYMPTOM_HI.getOrDefault(c, c)).toList();
            s.append(", लक्षण: ").append(String.join(", ", hiSymptoms));
        }
        s.append("। कृपया जाँच लें, क्या यह जानकारी सही है?");
        return s.toString();
    }

    private void addUniqueNote(List<String> notes, String text) {
        if (notes != null && !notes.contains(text)) notes.add(text);
    }
}
