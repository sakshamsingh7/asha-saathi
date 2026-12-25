package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.dto.DueItem;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class ScheduleService {

    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;
    private final ObjectMapper mapper = new ObjectMapper();
    private JsonNode cfg;

    public ScheduleService(BeneficiaryRepository beneficiaries, VisitRepository visits) {
        this.beneficiaries = beneficiaries;
        this.visits = visits;
    }

    @PostConstruct
    void load() throws Exception {
        try (InputStream in = new ClassPathResource("schedule.json").getInputStream()) {
            cfg = mapper.readTree(in);
        }
    }

    public JsonNode config() { return cfg; }

    public List<DueItem> dueList(LocalDate asOf) {
        List<DueItem> out = new ArrayList<>();
        int grace = cfg.path("overdueGraceDays").asInt(1);

        for (Beneficiary b : beneficiaries.findAll()) {
            List<Visit> done = visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(b.id);

            // Schedule ANC only while still PREGNANT (never after POSTNATAL delivery transition)
            if ("PREGNANT".equals(b.type) && b.lmp != null) {
                for (JsonNode m : cfg.path("ancMonths")) {
                    int month = m.asInt();
                    LocalDate due = b.lmp.plusMonths(month);
                    if (due.isAfter(asOf.plusDays(14))) continue;
                    if (hasVisitNear(done, "ANC", due, 20)) continue;
                    out.add(build(b, "ANC", "ANC checkup - " + month + "va mahina", due, asOf, grace));
                    break;
                }
            }

            if ("NEWBORN".equals(b.type) && b.birthDate != null) {
                String field = "HOME".equals(b.deliveryPlace) ? "hbncDaysHomeDelivery" : "hbncDaysFacilityDelivery";
                for (JsonNode dNode : cfg.path(field)) {
                    int day = dNode.asInt();
                    LocalDate due = b.birthDate.plusDays(day);
                    if (due.isAfter(asOf.plusDays(7))) continue;
                    if (hasVisitNear(done, "HBNC", due, 2)) continue;
                    out.add(build(b, "HBNC", "HBNC visit - din " + day, due, asOf, grace));
                    break;
                }
            }

            if ("CHILD".equals(b.type) && b.birthDate != null) {
                for (JsonNode m : cfg.path("hbycMonths")) {
                    int month = m.asInt();
                    LocalDate due = b.birthDate.plusMonths(month);
                    if (due.isAfter(asOf.plusDays(14))) continue;
                    if (hasVisitNear(done, "HBYC", due, 20)) continue;
                    out.add(build(b, "HBYC", "HBYC visit - " + month + " mahine", due, asOf, grace));
                    break;
                }
            }

            if (("NEWBORN".equals(b.type) || "CHILD".equals(b.type)) && b.birthDate != null) {
                int window = cfg.path("immunizationWindowDays").asInt(10);
                for (JsonNode dose : cfg.path("immunizationSchedule")) {
                    int ageDays = dose.path("ageDays").asInt();
                    String vaccine = dose.path("vaccine").asText();
                    LocalDate due = b.birthDate.plusDays(ageDays);
                    if (due.isAfter(asOf.plusDays(14))) continue;
                    if (hasVisitNear(done, "IMMUNIZATION", due, window)) continue;
                    out.add(build(b, "IMMUNIZATION", "Teeka: " + vaccine, due, asOf, grace));
                    break;
                }
            }

            if (("ADULT".equals(b.type) || "POSTNATAL".equals(b.type))
                    && b.age != null && b.age >= cfg.path("ncdScreeningAgeMin").asInt(30)) {
                int interval = cfg.path("ncdScreeningIntervalDays").asInt(180);
                LocalDate lastScreen = lastVisitDate(done, "NCD");
                LocalDate baseDate = b.createdOn != null ? b.createdOn : asOf;
                LocalDate due = lastScreen == null ? baseDate : lastScreen.plusDays(interval);
                if (!due.isAfter(asOf.plusDays(14))) {
                    out.add(build(b, "NCD", "CBAC / NCD screening due", due, asOf, grace));
                }
            }
        }

        out.sort((a, b) -> b.priority - a.priority);
        return out;
    }

    private DueItem build(Beneficiary b, String kind, String task, LocalDate due, LocalDate asOf, int grace) {
        DueItem item = new DueItem(b.id, b.name, b.village, b.type, task, due);
        item.kind = kind;
        item.highRisk = b.highRisk;
        item.daysLate = ChronoUnit.DAYS.between(due, asOf);
        if (item.daysLate > grace) item.status = "OVERDUE";
        else if (item.daysLate >= 0) item.status = "TODAY";
        else item.status = "UPCOMING";

        item.priority = (b.highRisk ? 1000 : 0)
                + (int) Math.min(500, Math.max(0, item.daysLate) * 10)
                + ("TODAY".equals(item.status) ? 50 : 0);
        return item;
    }

    private LocalDate lastVisitDate(List<Visit> done, String kind) {
        for (Visit v : done) if (kind.equals(v.kind) && v.visitDate != null) return v.visitDate;
        return null;
    }

    private boolean hasVisitNear(List<Visit> done, String kind, LocalDate due, int windowDays) {
        for (Visit v : done) {
            if (!kind.equals(v.kind) || v.visitDate == null) continue;
            if (Math.abs(ChronoUnit.DAYS.between(v.visitDate, due)) <= windowDays) return true;
        }
        return false;
    }
}
