package in.ashasaathi.service;

import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class HistoryService {

    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;

    public HistoryService(BeneficiaryRepository beneficiaries, VisitRepository visits) {
        this.beneficiaries = beneficiaries;
        this.visits = visits;
    }

    public Map<String, Object> history(Long beneficiaryId) {
        Beneficiary b = beneficiaries.findById(beneficiaryId)
                .orElseThrow(() -> new NoSuchElementException("No beneficiary with id " + beneficiaryId));
        List<Visit> timeline = visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(beneficiaryId);

        List<Map<String, Object>> linked = new ArrayList<>();
        if (b.motherId != null) {
            beneficiaries.findById(b.motherId).ifPresent(m ->
                    linked.add(Map.of("id", m.id, "name", m.name, "type", m.type, "relation", "Mother (separate record)")));
        }
        for (Beneficiary c : beneficiaries.findByMotherId(b.id)) {
            linked.add(Map.of("id", c.id, "name", c.name, "type", c.type, "relation", "Newborn / Child (separate record)"));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("beneficiary", b);
        out.put("linkedRecords", linked);
        out.put("timeline", timeline);
        out.put("lastKnown", lastKnownVitals(timeline));
        out.put("pendingReferral", !timeline.isEmpty() && timeline.get(0).referred);
        out.put("visitCount", timeline.size());
        return out;
    }

    private Map<String, Object> lastKnownVitals(List<Visit> timeline) {
        Map<String, Object> last = new LinkedHashMap<>();
        for (Visit v : timeline) {
            if (v.bpSys != null && v.bpDia != null && !last.containsKey("bp")) {
                last.put("bp", Map.of("value", v.bpSys + "/" + v.bpDia, "date", v.visitDate));
            }
            if (v.weightKg != null && !last.containsKey("weightKg")) {
                last.put("weightKg", Map.of("value", v.weightKg, "date", v.visitDate));
            }
            if (v.tempF != null && !last.containsKey("tempF")) {
                last.put("tempF", Map.of("value", v.tempF, "date", v.visitDate));
            }
            if (v.hb != null && !last.containsKey("hb")) {
                last.put("hb", Map.of("value", v.hb, "date", v.visitDate));
            }
            if (v.sugar != null && !last.containsKey("sugar")) {
                last.put("sugar", Map.of("value", v.sugar, "date", v.visitDate));
            }
        }
        return last;
    }
}
