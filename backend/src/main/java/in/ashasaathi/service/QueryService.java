package in.ashasaathi.service;

import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.dto.DueItem;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Deterministic natural-language & voice query engine backed 100% by PostgreSQL.
 * Supports Devanagari Hindi, Romanised Hinglish, Marathi, and English questions — never invents data.
 * Returns both human-readable `answer` and crisp Devanagari `answerDevanagari` for Bulbul v4 Pro read-back.
 */
@Service
public class QueryService {

    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;
    private final ScheduleService schedule;
    private final ClaimService claims;

    public QueryService(BeneficiaryRepository beneficiaries, VisitRepository visits,
                        ScheduleService schedule, ClaimService claims) {
        this.beneficiaries = beneficiaries;
        this.visits = visits;
        this.schedule = schedule;
        this.claims = claims;
    }

    public Map<String, Object> ask(String rawQuestion) {
        String romanised = Transliteration.romanise(rawQuestion == null ? "" : rawQuestion);
        String q = romanised.toLowerCase(Locale.ROOT).replaceAll("[?!.,।]", " ").replaceAll("\\s+", " ").trim();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("question", rawQuestion);
        out.put("records", List.of());

        if (q.isEmpty()) {
            return reply(out,
                    "Koi sawaal boliye ya likhiye, jaise: 'Kiske ghar jaana hai?', 'Is mahine kitna hisaab bana?', ya kisi ka naam.",
                    "कोई सवाल बोलिए या लिखिए, जैसे किसके घर जाना है, इस महीने कितना हिसाब बना, या किसी लाभार्थी का नाम।");
        }

        // 1. Named beneficiary lookup first (also resolves "Riya ka baby" -> linked child if baby/teeka asked)
        Beneficiary named = findNamedBeneficiary(q);
        if (named != null) {
            return answerAboutPerson(named, q, out);
        }

        // 2. Monthly claim / hisaab / earnings / incentive
        if (containsAny(q, "hisaab", "hisab", "paisa", "paise", "rupaye", "rupee", "incentive", "claim", "kamai", "kitna bana")) {
            YearMonth ym = YearMonth.now();
            Map<String, Object> sheet = claims.monthlySheet(ym);
            int visitsCount = ((Number) sheet.getOrDefault("visitsRecorded", 0)).intValue();
            int verified = ((Number) sheet.getOrDefault("verifiedTotalInr", 0)).intValue();
            int estimated = ((Number) sheet.getOrDefault("estimatedTotalInr", 0)).intValue();
            int exportedVisitsCount = ((Number) sheet.getOrDefault("exportedVisitsCount", 0)).intValue();
            int exportedEstimated = ((Number) sheet.getOrDefault("exportedEstimatedTotalInr", 0)).intValue();
            out.put("useTab", "claim");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> lines = (List<Map<String, Object>>) sheet.getOrDefault("lines", List.of());
            out.put("records", lines);
            String exportedTailEn = exportedVisitsCount > 0
                    ? " (" + exportedVisitsCount + " visit(s), ₹" + exportedEstimated + " already exported & shared.)"
                    : "";
            String exportedTailHi = exportedVisitsCount > 0
                    ? " इसके अलावा " + exportedVisitsCount + " विज़िट (" + exportedEstimated + " रुपये) पहले ही एक्सपोर्ट और शेयर की जा चुकी हैं।"
                    : "";
            return reply(out,
                    "Is mahine (" + ym + ") " + visitsCount + " visit(s) pending hain. Estimated total ₹" + estimated
                            + " hai (verified NHM ₹" + verified + " + indicative state-NHM reference rates)." + exportedTailEn,
                    "इस महीने " + visitsCount + " विज़िट पेंडिंग हैं। आपका अनुमानित कुल हिसाब " + estimated
                            + " रुपये है, जिसमें वेरिफाइड एनएचएम " + verified + " रुपये शामिल हैं।" + exportedTailHi);
        }

        // 3. Today's completed visits
        if ((containsAny(q, "aaj", "today")) && containsAny(q, "kitni visit", "kitne visit", "complete", "hui", "kaam kiya", "kya kiya")) {
            LocalDate today = LocalDate.now();
            List<Visit> todayVisits = visits.findByVisitDateBetween(today, today);
            out.put("records", todayVisits);
            if (todayVisits.isEmpty()) {
                return reply(out,
                        "Aaj abhi tak koi visit save nahi hui hai.",
                        "आज अभी तक कोई विज़िट सेव नहीं हुई है।");
            }
            String names = todayVisits.stream().limit(5).map(v -> v.beneficiaryName + " (" + v.kind + ")")
                    .reduce((a, b) -> a + ", " + b).orElse("");
            return reply(out,
                    "Aaj kul " + todayVisits.size() + " visit(s) complete hui hain: " + names + ".",
                    "आज कुल " + todayVisits.size() + " विज़िट पूरी हुई हैं: " + names + "।");
        }

        // 4. Immunization / Teeka due across all children
        if (containsAny(q, "immunization", "teeka", "tika", "lasikaran", "vaccine", "bcg", "opv", "penta")) {
            List<DueItem> due = schedule.dueList(LocalDate.now()).stream()
                    .filter(d -> "IMMUNIZATION".equals(d.kind) || (d.task != null && d.task.toLowerCase(Locale.ROOT).contains("teeka")))
                    .toList();
            out.put("records", due);
            out.put("useTab", "due");
            if (due.isEmpty()) {
                return reply(out,
                        "Abhi kisi bachche ka teeka due nahi dikh raha.",
                        "अभी किसी बच्चे का टीका ड्यू नहीं दिख रहा है।");
            }
            String summary = due.stream().limit(4).map(d -> d.name + " (" + d.task + ", due " + d.dueDate + ")")
                    .reduce((a, b) -> a + "; " + b).orElse("");
            return reply(out,
                    due.size() + " bachche/bachchon ka teeka due hai: " + summary + ".",
                    due.size() + " बच्चों का टीका ड्यू है: " + summary + "।");
        }

        // 5. High-risk / Red alert / danger cases
        if (containsAny(q, "high risk", "khatre", "khatra", "red alert", "danger", "emergency", "risk", "soojan", "sujan", "bukhar")) {
            List<Beneficiary> hr = beneficiaries.findByHighRiskTrue();
            out.put("records", hr);
            out.put("useTab", "risk");
            if (hr.isEmpty()) {
                return reply(out,
                        "Abhi koi active high-risk case darj nahi hai.",
                        "अभी कोई हाई रिस्क केस दर्ज नहीं है।");
            }
            String summary = hr.stream().limit(5)
                    .map(b -> b.name + (b.highRiskReason != null ? " (" + b.highRiskReason + ")" : ""))
                    .reduce((a, b) -> a + "; " + b).orElse("");
            return reply(out,
                    hr.size() + " high-risk case(s) active hain: " + summary + ".",
                    "अभी " + hr.size() + " हाई रिस्क केस दर्ज हैं: "
                            + hr.stream().limit(5).map(b -> b.name).reduce((a, b) -> a + ", " + b).orElse("") + "।");
        }

        // 6. Pending referrals
        if (containsAny(q, "referral", "refer", "phc", "hospital")) {
            List<Visit> referred = visits.findAllByOrderByVisitDateDescIdDesc().stream().filter(v -> v.referred).toList();
            out.put("records", referred);
            out.put("useTab", "risk");
            if (referred.isEmpty()) {
                return reply(out,
                        "Abhi koi referral record nahi hai.",
                        "अभी कोई रेफ़रल रिकॉर्ड नहीं है।");
            }
            String names = referred.stream().limit(5).map(v -> v.beneficiaryName + " (" + v.visitDate + ")")
                    .reduce((a, b) -> a + ", " + b).orElse("");
            return reply(out,
                    referred.size() + " visit(s) mein referral flagged hai: " + names + ".",
                    referred.size() + " विज़िट में रेफ़रल फ्लैग है: " + names + "।");
        }

        // 7. Due / "Kiske ghar jaana hai?" / follow-ups
        if (containsAny(q, "kiske ghar", "kisake ghara", "kahan jaana", "kaha jana", "aaj ki visit", "due", "follow up", "pending")) {
            List<DueItem> due = schedule.dueList(LocalDate.now());
            out.put("records", due);
            out.put("useTab", "due");
            if (due.isEmpty()) {
                return reply(out,
                        "Aaj koi follow-up visit due nahi hai.",
                        "आज कोई फॉलो-अप विज़िट ड्यू नहीं है।");
            }
            String summary = due.stream().limit(5).map(d -> d.name + " (" + d.task + ")")
                    .reduce((a, b) -> a + ", " + b).orElse("");
            return reply(out,
                    due.size() + " follow-up visit(s) due hain: " + summary + ".",
                    "आज " + due.size() + " फॉलो-अप विज़िट ड्यू हैं: " + summary + "।");
        }

        // 8. Weekly / monthly newborn HBNC or ANC counts
        if (containsAny(q, "hafte", "haphte", "week") && containsAny(q, "newborn", "hbnc", "navjat", "navajata", "bachch")) {
            LocalDate weekAgo = LocalDate.now().minusDays(7);
            List<Visit> recent = visits.findByVisitDateBetween(weekAgo, LocalDate.now()).stream()
                    .filter(v -> "HBNC".equals(v.kind)).toList();
            out.put("records", recent);
            return reply(out,
                    "Pichhle 7 dino mein " + recent.size() + " newborn (HBNC) visit(s) darj hui hain.",
                    "पिछले 7 दिनों में " + recent.size() + " नवजात विज़िट दर्ज हुई हैं।");
        }

        if (containsAny(q, "mahine", "month") && containsAny(q, "hbnc", "newborn", "anc", "visit")) {
            YearMonth ym = YearMonth.now();
            List<Visit> allMonth = visits.findByVisitDateBetween(ym.atDay(1), ym.atEndOfMonth());
            if (containsAny(q, "hbnc", "newborn")) {
                List<Visit> hbnc = allMonth.stream().filter(v -> "HBNC".equals(v.kind)).toList();
                out.put("records", hbnc);
                return reply(out,
                        "Is mahine " + hbnc.size() + " HBNC newborn visit(s) darj hui hain.",
                        "इस महीने " + hbnc.size() + " नवजात विज़िट दर्ज हुई हैं।");
            }
            if (q.contains("anc")) {
                List<Visit> anc = allMonth.stream().filter(v -> "ANC".equals(v.kind)).toList();
                out.put("records", anc);
                return reply(out,
                        "Is mahine " + anc.size() + " ANC garbhvati visit(s) darj hui hain.",
                        "इस महीने " + anc.size() + " गर्भवती जाँच दर्ज हुई हैं।");
            }
            out.put("records", allMonth);
            return reply(out,
                    "Is mahine kul " + allMonth.size() + " visit(s) darj hui hain.",
                    "इस महीने कुल " + allMonth.size() + " विज़िट दर्ज हुई हैं।");
        }

        // 9. Total registered people / mothers / babies count
        if (containsAny(q, "kitne", "kitane", "kitni", "total", "register", "sab log", "list", "kaun kaun")) {
            List<Beneficiary> all = beneficiaries.findAllByOrderByIdDesc();
            long preg = all.stream().filter(b -> "PREGNANT".equals(b.type)).count();
            long post = all.stream().filter(b -> "POSTNATAL".equals(b.type)).count();
            long babies = all.stream().filter(b -> "NEWBORN".equals(b.type) || "CHILD".equals(b.type)).count();
            out.put("records", all);
            return reply(out,
                    "Database mein kul " + all.size() + " log register hain ("
                            + preg + " pregnant, " + post + " postnatal, " + babies + " newborn/child).",
                    "डेटाबेस में कुल " + all.size() + " लोग रजिस्टर हैं, जिनमें " + preg + " गर्भवती, "
                            + post + " प्रसूता और " + babies + " नवजात या बच्चे हैं।");
        }

        // 10. Village lookup
        List<Beneficiary> byVillage = beneficiaries.findAllByOrderByIdDesc().stream()
                .filter(b -> b.village != null && !b.village.isBlank()
                        && q.contains(VisitService.normalizeName(b.village)))
                .toList();
        if (!byVillage.isEmpty()) {
            String vName = byVillage.get(0).village;
            String names = byVillage.stream().map(b -> b.name + " (" + b.type + ")").reduce((a, b) -> a + ", " + b).orElse("");
            out.put("records", byVillage);
            return reply(out,
                    vName + " mein " + byVillage.size() + " registered beneficiary hain: " + names + ".",
                    vName + " गाँव में " + byVillage.size() + " लाभार्थी रजिस्टर हैं: " + names + "।");
        }

        // 11. Helpful live summary fallback (never a dead-end)
        long total = beneficiaries.count();
        int dueCount = schedule.dueList(LocalDate.now()).size();
        int hrCount = beneficiaries.findByHighRiskTrue().size();
        return reply(out,
                "Yeh sawaal seedhe match nahi hua. Abhi register mein " + total + " log, " + dueCount
                        + " due follow-up, aur " + hrCount
                        + " high-risk case hain. Kisi ka naam, 'teeka kab hai', 'high risk', ya 'hisaab kitna bana' poochhkar dekhiye.",
                "अभी रजिस्टर में " + total + " लोग, " + dueCount + " ड्यू विज़िट और " + hrCount
                        + " हाई रिस्क केस दर्ज हैं। कृपया किसी का नाम, टीका, हाई रिस्क या महीने का हिसाब पूछकर देखें।");
    }

    private Beneficiary findNamedBeneficiary(String q) {
        List<Beneficiary> all = beneficiaries.findAllByOrderByIdDesc();
        boolean askingAboutBaby = containsAny(q, "baby", "bachch", "beta", "beti", "newborn", "teeka", "tika", "vaccine");

        // Exact full name match first
        for (Beneficiary b : all) {
            if (b.name == null) continue;
            String full = VisitService.normalizeName(b.name);
            if (full.length() >= 3 && q.contains(full)) {
                if (askingAboutBaby && ("PREGNANT".equals(b.type) || "POSTNATAL".equals(b.type))) {
                    List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
                    if (kids.size() == 1 && !containsAny(q, "kaun", "kitne")) return kids.get(0);
                }
                return b;
            }
        }
        // First name match
        for (Beneficiary b : all) {
            if (b.name == null) continue;
            String first = VisitService.normalizeName(b.name).split(" ")[0];
            if (first.length() >= 3 && !first.equals("baby") && q.contains(first)) {
                if (askingAboutBaby && ("PREGNANT".equals(b.type) || "POSTNATAL".equals(b.type))) {
                    List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
                    if (kids.size() == 1 && !containsAny(q, "kaun", "kitne")) return kids.get(0);
                }
                return b;
            }
        }
        return null;
    }

    private Map<String, Object> answerAboutPerson(Beneficiary b, String q, Map<String, Object> out) {
        List<Visit> timeline = visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(b.id);

        // Next Teeka / Vaccine for this person (or their linked child)
        if (containsAny(q, "teeka", "tika", "vaccine", "immunization", "bcg", "opv", "penta")) {
            List<DueItem> allDue = schedule.dueList(LocalDate.now());
            List<DueItem> mine = allDue.stream()
                    .filter(d -> Objects.equals(d.beneficiaryId, b.id) && "IMMUNIZATION".equals(d.kind))
                    .toList();
            if (mine.isEmpty()) {
                List<Long> kidIds = beneficiaries.findByMotherId(b.id).stream().map(k -> k.id).toList();
                mine = allDue.stream()
                        .filter(d -> kidIds.contains(d.beneficiaryId) && "IMMUNIZATION".equals(d.kind))
                        .toList();
            }
            out.put("records", mine);
            out.put("useTab", "due");
            if (mine.isEmpty()) {
                return reply(out,
                        b.name + " ke liye abhi koi teeka due nahi hai.",
                        b.name + " के लिए अभी कोई टीका ड्यू नहीं है।");
            }
            DueItem next = mine.get(0);
            return reply(out,
                    next.name + " ka agla " + next.task + " due date " + next.dueDate + " hai (" + (next.normNote == null ? "UIP norm" : next.normNote) + ").",
                    next.name + " का अगला " + next.task + " की तारीख़ " + next.dueDate + " है।");
        }

        // Next due visit / schedule
        if (containsAny(q, "agla", "agli", "next", "due", "kab jaana", "kab jana", "hbnc", "anc")) {
            List<DueItem> mine = schedule.dueList(LocalDate.now()).stream()
                    .filter(d -> Objects.equals(d.beneficiaryId, b.id))
                    .toList();
            out.put("records", mine);
            out.put("useTab", "due");
            if (mine.isEmpty()) {
                return reply(out,
                        b.name + " ke liye abhi koi agli visit due nahi hai.",
                        b.name + " के लिए अभी कोई अगली विज़िट ड्यू नहीं है।");
            }
            String list = mine.stream().map(d -> d.task + " (" + d.dueDate + ")").reduce((x, y) -> x + ", " + y).orElse("");
            return reply(out,
                    b.name + " ki agli due visit(s): " + list + ".",
                    b.name + " की अगली ड्यू विज़िट है: " + list + "।");
        }

        // Symptoms / danger signs / high-risk status
        if (containsAny(q, "lakshan", "symptom", "bukhar", "fever", "sujan", "soojan", "high risk", "khatra", "alert", "tabiyat", "haal")) {
            Visit latest = timeline.isEmpty() ? null : timeline.get(0);
            String sym = (latest != null && latest.symptoms != null && !latest.symptoms.isBlank()) ? latest.symptoms : "koi lakshan darj nahi";
            String riskText = b.highRisk ? ("HIGH RISK (" + (b.highRiskReason == null ? "danger sign" : b.highRiskReason) + ")") : "normal risk";
            out.put("records", latest == null ? List.of(b) : List.of(latest));
            return reply(out,
                    b.name + " ka status: " + riskText + ". Pichhli visit ke lakshan: " + sym + ".",
                    b.name + " की स्थिति " + (b.highRisk ? "हाई रिस्क है" : "सामान्य है") + "। दर्ज लक्षण: " + sym + "।");
        }

        if (containsAny(q, "maa", "mother", "mata")) {
            if (b.motherId != null) {
                Optional<Beneficiary> mom = beneficiaries.findById(b.motherId);
                if (mom.isPresent()) {
                    out.put("records", List.of(mom.get()));
                    return reply(out,
                            b.name + " ki linked mother hain: " + mom.get().name + " (ID #" + mom.get().id + ", " + mom.get().type + ").",
                            b.name + " की माता का नाम " + mom.get().name + " है।");
                }
            }
            return reply(out,
                    b.name + " ke record ke saath koi mother linked nahi hai.",
                    b.name + " के रिकॉर्ड के साथ कोई माता लिंक नहीं है।");
        }

        if (containsAny(q, "bachch", "baby", "child", "beta", "beti")) {
            List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
            out.put("records", kids);
            if (kids.isEmpty()) {
                return reply(out,
                        b.name + " ke saath abhi koi newborn/child linked nahi hai.",
                        b.name + " के साथ अभी कोई बच्चा लिंक नहीं है।");
            }
            String names = kids.stream().map(k -> k.name + " (" + k.type + ")").reduce((a, c) -> a + ", " + c).orElse("");
            return reply(out,
                    b.name + " ke " + kids.size() + " linked bachche hain: " + names + ".",
                    b.name + " के " + kids.size() + " लिंक किए गए बच्चे हैं: " + names + "।");
        }

        if (containsAny(q, "bp", "bipi", "blood pressure")) {
            Visit withBp = timeline.stream().filter(v -> v.bpSys != null).findFirst().orElse(null);
            out.put("records", withBp == null ? List.of() : List.of(withBp));
            return withBp == null
                    ? reply(out, b.name + " ka koi BP darj nahi hai.", b.name + " का कोई ब्लड प्रेशर दर्ज नहीं है।")
                    : reply(out, b.name + " ka pichhla BP " + withBp.bpSys + "/" + withBp.bpDia + " tha (" + withBp.visitDate + ").",
                            b.name + " का पिछला ब्लड प्रेशर " + withBp.bpSys + " बटा " + withBp.bpDia + " था।");
        }

        if (containsAny(q, "vajan", "wajan", "weight")) {
            Visit withWt = timeline.stream().filter(v -> v.weightKg != null).findFirst().orElse(null);
            out.put("records", withWt == null ? List.of() : List.of(withWt));
            return withWt == null
                    ? reply(out, b.name + " ka koi vajan darj nahi hai.", b.name + " का कोई वज़न दर्ज नहीं है।")
                    : reply(out, b.name + " ka pichhla vajan " + withWt.weightKg + " kg tha (" + withWt.visitDate + ").",
                            b.name + " का पिछला वज़न " + withWt.weightKg + " किलो था।");
        }

        if (containsAny(q, "temp", "tapman", "temperature")) {
            Visit withTemp = timeline.stream().filter(v -> v.tempF != null).findFirst().orElse(null);
            out.put("records", withTemp == null ? List.of() : List.of(withTemp));
            return withTemp == null
                    ? reply(out, b.name + " ka koi temperature darj nahi hai.", b.name + " का कोई तापमान दर्ज नहीं है।")
                    : reply(out, b.name + " ka pichhla temperature " + withTemp.tempF + "°F tha (" + withTemp.visitDate + ").",
                            b.name + " का पिछला तापमान " + withTemp.tempF + " डिग्री था।");
        }

        if (containsAny(q, "hb", "haemoglobin", "hemoglobin", "khoon")) {
            Visit withHb = timeline.stream().filter(v -> v.hb != null).findFirst().orElse(null);
            out.put("records", withHb == null ? List.of() : List.of(withHb));
            return withHb == null
                    ? reply(out, b.name + " ka koi Hb darj nahi hai.", b.name + " का कोई हीमोग्लोबिन दर्ज नहीं है।")
                    : reply(out, b.name + " ka pichhla Hb " + withHb.hb + " g/dL tha (" + withHb.visitDate + ").",
                            b.name + " का पिछला हीमोग्लोबिन " + withHb.hb + " था।");
        }

        if (q.contains("sugar")) {
            Visit withSugar = timeline.stream().filter(v -> v.sugar != null).findFirst().orElse(null);
            out.put("records", withSugar == null ? List.of() : List.of(withSugar));
            return withSugar == null
                    ? reply(out, b.name + " ka koi blood sugar darj nahi hai.", b.name + " का कोई शुगर दर्ज नहीं है।")
                    : reply(out, b.name + " ka pichhla sugar " + withSugar.sugar + " mg/dL tha (" + withSugar.visitDate + ").",
                            b.name + " का पिछला ब्लड शुगर " + withSugar.sugar + " था।");
        }

        if (containsAny(q, "last visit", "kab hui", "kab gayi", "pichhli visit")) {
            out.put("records", timeline.isEmpty() ? List.of() : List.of(timeline.get(0)));
            return timeline.isEmpty()
                    ? reply(out, b.name + " ki koi visit abhi darj nahi hai.", b.name + " की कोई विज़िट अभी दर्ज नहीं है।")
                    : reply(out, b.name + " ki last visit " + timeline.get(0).visitDate + " ko hui thi (" + timeline.get(0).kind + ").",
                            b.name + " की पिछली विज़िट " + timeline.get(0).visitDate + " को हुई थी।");
        }

        List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
        String familyInfo = kids.isEmpty() ? "" : " · Linked children: " + kids.stream().map(k -> k.name).reduce((x, y) -> x + ", " + y).orElse("");
        String riskInfo = b.highRisk ? " · HIGH RISK" : "";
        out.put("records", timeline);
        return reply(out,
                b.name + " (" + b.type + (b.village != null ? ", " + b.village : "") + riskInfo + ") ke liye "
                        + timeline.size() + " visit(s) darj hain" + familyInfo + ".",
                b.name + " के लिए कुल " + timeline.size() + " विज़िट दर्ज हैं"
                        + (b.highRisk ? " और यह केस हाई रिस्क में है।" : "।"));
    }

    private Map<String, Object> reply(Map<String, Object> out, String ans, String devanagari) {
        out.put("answer", ans);
        out.put("answerDevanagari", devanagari);
        return out;
    }

    private static boolean containsAny(String text, String... keys) {
        for (String k : keys) {
            if (text.contains(k)) return true;
        }
        return false;
    }
}
