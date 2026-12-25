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
 * Deterministic natural-language query engine backed 100% by real PostgreSQL records.
 * Supports Devanagari Hindi, Romanised Hinglish, Marathi, and English questions — never invents data.
 */
@Service
public class QueryService {

    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;
    private final ScheduleService schedule;

    public QueryService(BeneficiaryRepository beneficiaries, VisitRepository visits, ScheduleService schedule) {
        this.beneficiaries = beneficiaries;
        this.visits = visits;
        this.schedule = schedule;
    }

    public Map<String, Object> ask(String rawQuestion) {
        String romanised = Transliteration.romanise(rawQuestion == null ? "" : rawQuestion);
        String q = romanised.toLowerCase(Locale.ROOT).replaceAll("[?!.,।]", " ").replaceAll("\\s+", " ").trim();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("question", rawQuestion);
        out.put("records", List.of());

        if (q.isEmpty()) {
            out.put("answer", "Koi sawaal likhiye, jaise: 'Kiske ghar jaana hai?' ya 'Kitne log register hain?'");
            return out;
        }

        // 1. Named beneficiary lookup first
        Beneficiary named = findNamedBeneficiary(q);
        if (named != null) {
            return answerAboutPerson(named, q, out);
        }

        // 2. Due / "Kiske ghar jaana hai?" / pending visits
        if (q.contains("kiske ghar") || q.contains("kisake ghara") || q.contains("kahan jaana") || q.contains("aaj ki visit")
                || (q.contains("pending") && (q.contains("visit") || q.contains("ghar")))
                || q.contains("due visit")) {
            List<DueItem> due = schedule.dueList(LocalDate.now());
            out.put("answer", due.isEmpty()
                    ? "Aaj koi follow-up visit due nahi hai."
                    : due.size() + " follow-up visit(s) due hain: "
                      + due.stream().limit(5).map(d -> d.name + " (" + d.task + ")").reduce((a, b) -> a + ", " + b).orElse(""));
            out.put("records", due);
            out.put("useTab", "due");
            return out;
        }

        // 3. Pending referrals
        if (q.contains("referral") || q.contains("refer")) {
            List<Visit> referred = visits.findAllByOrderByVisitDateDescIdDesc().stream().filter(v -> v.referred).toList();
            out.put("answer", referred.isEmpty()
                    ? "Abhi koi referral record nahi hai."
                    : referred.size() + " visit(s) mein referral flagged hai.");
            out.put("records", referred);
            out.put("useTab", "risk");
            return out;
        }

        // 4. Weekly / monthly newborn HBNC counts
        if ((q.contains("hafte") || q.contains("haphte") || q.contains("week"))
                && (q.contains("newborn") || q.contains("hbnc") || q.contains("navjat") || q.contains("navajata"))) {
            LocalDate weekAgo = LocalDate.now().minusDays(7);
            List<Visit> recent = visits.findByVisitDateBetween(weekAgo, LocalDate.now()).stream()
                    .filter(v -> "HBNC".equals(v.kind)).toList();
            out.put("answer", "Pichhle 7 dino mein " + recent.size() + " newborn (HBNC) visit(s) darj hui hain.");
            out.put("records", recent);
            return out;
        }

        if ((q.contains("mahine") || q.contains("month")) && (q.contains("hbnc") || q.contains("newborn"))) {
            YearMonth ym = YearMonth.now();
            List<Visit> monthVisits = visits.findByVisitDateBetween(ym.atDay(1), ym.atEndOfMonth()).stream()
                    .filter(v -> "HBNC".equals(v.kind)).toList();
            out.put("answer", "Is mahine " + monthVisits.size() + " HBNC visit(s) darj hui hain.");
            out.put("records", monthVisits);
            return out;
        }

        // 5. Immunization due
        if (q.contains("immunization") || q.contains("teeka") || q.contains("tika") || q.contains("lasikaran") || q.contains("vaccine")) {
            List<DueItem> due = schedule.dueList(LocalDate.now()).stream()
                    .filter(d -> d.task != null && d.task.toLowerCase(Locale.ROOT).contains("teeka")).toList();
            out.put("answer", due.isEmpty()
                    ? "Abhi kisi bachche ka teeka due nahi dikh raha."
                    : due.size() + " bachche/bachchon ka teeka due hai.");
            out.put("records", due);
            out.put("useTab", "due");
            return out;
        }

        // 6. High-risk cases
        if (q.contains("high risk") || q.contains("khatre") || q.contains("risk")) {
            List<Beneficiary> hr = beneficiaries.findByHighRiskTrue();
            out.put("answer", hr.isEmpty()
                    ? "Abhi koi high-risk beneficiary darj nahi hai."
                    : hr.size() + " high-risk case(s) darj hain: "
                      + hr.stream().map(b -> b.name).reduce((a, b) -> a + ", " + b).orElse(""));
            out.put("records", hr);
            out.put("useTab", "risk");
            return out;
        }

        // 7. Total registered people / babies / pregnant count
        if (q.contains("kitne") || q.contains("kitane") || q.contains("kitni") || q.contains("total") || q.contains("register")) {
            List<Beneficiary> all = beneficiaries.findAllByOrderByIdDesc();
            long preg = all.stream().filter(b -> "PREGNANT".equals(b.type)).count();
            long post = all.stream().filter(b -> "POSTNATAL".equals(b.type)).count();
            long babies = all.stream().filter(b -> "NEWBORN".equals(b.type) || "CHILD".equals(b.type)).count();
            out.put("answer", "Database mein kul " + all.size() + " log register hain ("
                    + preg + " pregnant, " + post + " postnatal, " + babies + " newborn/child).");
            out.put("records", all);
            return out;
        }

        // 8. Village lookup
        List<Beneficiary> byVillage = beneficiaries.findAllByOrderByIdDesc().stream()
                .filter(b -> b.village != null && !b.village.isBlank()
                        && q.contains(VisitService.normalizeName(b.village)))
                .toList();
        if (!byVillage.isEmpty()) {
            String vName = byVillage.get(0).village;
            out.put("answer", vName + " mein " + byVillage.size() + " registered beneficiary hain: "
                    + byVillage.stream().map(b -> b.name + " (" + b.type + ")").reduce((a, b) -> a + ", " + b).orElse(""));
            out.put("records", byVillage);
            return out;
        }

        out.put("answer", "Yeh sawaal darj records se match nahi hua. Naam, village, 'kiske ghar jaana hai', ya 'kitne log register hain' poochhkar dekhiye.");
        return out;
    }

    private Beneficiary findNamedBeneficiary(String q) {
        List<Beneficiary> all = beneficiaries.findAllByOrderByIdDesc();
        for (Beneficiary b : all) {
            if (b.name == null) continue;
            String full = VisitService.normalizeName(b.name);
            if (full.length() >= 3 && q.contains(full)) return b;
        }
        for (Beneficiary b : all) {
            if (b.name == null) continue;
            String first = VisitService.normalizeName(b.name).split(" ")[0];
            if (first.length() >= 3 && q.contains(first)) return b;
        }
        return null;
    }

    private Map<String, Object> answerAboutPerson(Beneficiary b, String q, Map<String, Object> out) {
        List<Visit> timeline = visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(b.id);

        if (q.contains("maa") || q.contains("mother") || q.contains("mata")) {
            if (b.motherId != null) {
                Optional<Beneficiary> mom = beneficiaries.findById(b.motherId);
                if (mom.isPresent()) {
                    out.put("answer", b.name + " ki linked mother hain: " + mom.get().name + " (ID #" + mom.get().id + ", " + mom.get().type + ").");
                    out.put("records", List.of(mom.get()));
                    return out;
                }
            }
            out.put("answer", b.name + " ke record ke saath koi mother linked nahi hai.");
            return out;
        }

        if (q.contains("bachch") || q.contains("baby") || q.contains("child") || q.contains("beta") || q.contains("beti")) {
            List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
            out.put("answer", kids.isEmpty()
                    ? b.name + " ke saath abhi koi newborn/child linked nahi hai."
                    : b.name + " ke " + kids.size() + " linked bachche hain: "
                      + kids.stream().map(k -> k.name + " (" + k.type + ")").reduce((a, c) -> a + ", " + c).orElse(""));
            out.put("records", kids);
            return out;
        }

        if (q.contains("bp") || q.contains("bipi") || q.contains("blood pressure")) {
            Visit withBp = timeline.stream().filter(v -> v.bpSys != null).findFirst().orElse(null);
            out.put("answer", withBp == null
                    ? b.name + " ka koi BP darj nahi hai."
                    : b.name + " ka pichhla BP " + withBp.bpSys + "/" + withBp.bpDia + " tha (" + withBp.visitDate + ").");
            out.put("records", withBp == null ? List.of() : List.of(withBp));
            return out;
        }

        if (q.contains("vajan") || q.contains("wajan") || q.contains("weight")) {
            Visit withWt = timeline.stream().filter(v -> v.weightKg != null).findFirst().orElse(null);
            out.put("answer", withWt == null
                    ? b.name + " ka koi vajan darj nahi hai."
                    : b.name + " ka pichhla vajan " + withWt.weightKg + " kg tha (" + withWt.visitDate + ").");
            out.put("records", withWt == null ? List.of() : List.of(withWt));
            return out;
        }

        if (q.contains("sugar")) {
            Visit withSugar = timeline.stream().filter(v -> v.sugar != null).findFirst().orElse(null);
            out.put("answer", withSugar == null
                    ? b.name + " ka koi blood sugar darj nahi hai."
                    : b.name + " ka pichhla sugar " + withSugar.sugar + " mg/dL tha (" + withSugar.visitDate + ").");
            out.put("records", withSugar == null ? List.of() : List.of(withSugar));
            return out;
        }

        if (q.contains("last visit") || q.contains("kab hui") || q.contains("kab gayi")) {
            out.put("answer", timeline.isEmpty()
                    ? b.name + " ki koi visit abhi darj nahi hai."
                    : b.name + " ki last visit " + timeline.get(0).visitDate + " ko hui thi (" + timeline.get(0).kind + ").");
            out.put("records", timeline.isEmpty() ? List.of() : List.of(timeline.get(0)));
            return out;
        }

        List<Beneficiary> kids = beneficiaries.findByMotherId(b.id);
        String familyInfo = kids.isEmpty() ? "" : " · Linked children: " + kids.stream().map(k -> k.name).reduce((x, y) -> x + ", " + y).orElse("");
        out.put("answer", b.name + " (" + b.type + (b.village != null ? ", " + b.village : "") + ") ke liye "
                + timeline.size() + " visit(s) darj hain" + familyInfo + ".");
        out.put("records", timeline);
        return out;
    }
}
