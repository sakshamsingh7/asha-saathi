package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class HandoverService {

    private final VisitRepository visits;
    private final BeneficiaryRepository beneficiaries;
    private final RulesEngine rules;
    private final ObjectMapper mapper = new ObjectMapper();

    public HandoverService(VisitRepository visits, BeneficiaryRepository beneficiaries, RulesEngine rules) {
        this.visits = visits;
        this.beneficiaries = beneficiaries;
        this.rules = rules;
    }

    public Map<String, Object> build(Long visitId) {
        Visit v = visits.findById(visitId)
                .orElseThrow(() -> new NoSuchElementException("No visit with id " + visitId));
        Beneficiary b = v.beneficiaryId == null ? null : beneficiaries.findById(v.beneficiaryId).orElse(null);

        List<Map<String, Object>> firedRules = new ArrayList<>();
        try {
            JsonNode flags = mapper.readTree(v.flagsJson == null ? "[]" : v.flagsJson);
            for (JsonNode f : flags) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("severity", f.path("severity").asText());
                r.put("reason", f.path("en").asText());
                r.put("source", f.path("source").asText());
                r.put("rulesVersion", rules.version());
                firedRules.add(r);
            }
        } catch (Exception ignored) { }

        List<String> missing = new ArrayList<>();
        if (v.bpSys == null && !"HBNC".equals(v.kind)) missing.add("Blood pressure");
        if (v.tempF == null) missing.add("Temperature");
        if (v.weightKg == null) missing.add("Weight");
        if (v.hb == null && "ANC".equals(v.kind)) missing.add("Haemoglobin");

        Map<String, Object> previousVisit = null;
        List<Visit> history = v.beneficiaryId == null
                ? List.of()
                : visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(v.beneficiaryId);
        for (Visit prior : history) {
            if (!prior.id.equals(v.id)) {
                previousVisit = Map.of(
                        "date", String.valueOf(prior.visitDate),
                        "kind", prior.kind,
                        "severity", prior.severity == null ? "NONE" : prior.severity);
                break;
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("visitId", v.id);
        out.put("beneficiaryName", v.beneficiaryName);
        out.put("village", b == null ? null : b.village);
        out.put("age", b == null ? null : b.age);
        out.put("visitDate", v.visitDate);
        out.put("visitKind", v.kind);
        out.put("measurements", measurements(v));
        out.put("symptoms", v.symptoms == null || v.symptoms.isBlank()
                ? List.of() : List.of(v.symptoms.split(",")));
        out.put("firedRules", firedRules);
        out.put("missingInformation", missing);
        out.put("previousVisit", previousVisit);
        out.put("referralStatus", v.referred ? "Referral recommended" : "No referral triggered");
        out.put("generatedNote", "This summary reflects only what the ASHA recorded and confirmed. "
                + "It names the configured rule that fired and its source; it is not a diagnosis.");
        return out;
    }

    private Map<String, Object> measurements(Visit v) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (v.bpSys != null && v.bpDia != null) m.put("bp", v.bpSys + "/" + v.bpDia);
        if (v.tempF != null) m.put("tempF", v.tempF);
        if (v.weightKg != null) m.put("weightKg", v.weightKg);
        if (v.hb != null) m.put("hb", v.hb);
        if (v.sugar != null) m.put("sugar", v.sugar);
        return m;
    }
}
