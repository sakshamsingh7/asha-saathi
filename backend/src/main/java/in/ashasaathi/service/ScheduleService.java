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
import java.util.Locale;

/**
 * Computes live follow-up visits and immunizations strictly from PostgreSQL records
 * using Government of India MoHFW / NHM (4-ANC, HBNC, HBYC) and UIP vaccination norms.
 *
 * Key guarantees:
 * 1. Never fires stale historical overdue alerts from BEFORE a beneficiary was registered.
 * 2. Registering a visit immediately advances the schedule to the NEXT due milestone.
 * 3. Enforces UIP age cutoffs (Hep B-0 <= 24h, OPV-0 <= 15 days, BCG <= 1 yr; 6w/10w/14w/9m/16m).
 */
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
            LocalDate effectiveStart = earliestAnchorDate(b, done, asOf);

            // 1. PREGNANT -> Official MoHFW 4-ANC Schedule (only while PREGNANT; stops on POSTNATAL)
            if ("PREGNANT".equals(b.type) && b.lmp != null) {
                int maxRecordedMonth = maxRecordedPregnancyMonth(done);
                boolean visitedAncToday = hasVisitOnDate(done, "ANC", asOf);

                for (JsonNode node : cfg.path("ancSchedule")) {
                    int month = node.path("month").asInt();
                    String label = node.path("label").asText("ANC checkup - " + month + "va mahina");
                    String norm = node.path("norm").asText("MoHFW 4-ANC schedule");
                    LocalDate due = b.lmp.plusMonths(month);

                    // Skip historical milestones predating registration by > 7 days
                    if (due.isBefore(effectiveStart.minusDays(7))) continue;
                    // Skip milestones already covered by a recorded pregnancy-month visit
                    if (maxRecordedMonth >= month) continue;
                    if (hasVisitNear(done, "ANC", due, 21)) continue;
                    // If an ANC checkup was already done today, don't nag again today
                    if (visitedAncToday && !due.isAfter(asOf)) continue;
                    if (due.isAfter(asOf.plusDays(21))) continue;

                    out.add(build(b, "ANC", label, norm, due, asOf, grace));
                    break;
                }
            }

            // 2. NEWBORN -> Official MoHFW HBNC Schedule (Facility: 3,7,14,21,28,42 | Home: 1,3,7,14,21,28,42)
            if ("NEWBORN".equals(b.type) && b.birthDate != null) {
                boolean isHome = "HOME".equals(b.deliveryPlace);
                String field = isHome ? "hbncDaysHomeDelivery" : "hbncDaysFacilityDelivery";
                String hbncNorm = isHome
                        ? "MoHFW HBNC (Home delivery — 7 visits): Days 1, 3, 7, 14, 21, 28, 42"
                        : "MoHFW HBNC (Facility delivery — 6 visits): Days 3, 7, 14, 21, 28, 42";
                int maxRecordedDay = maxRecordedHbncDay(done);
                boolean visitedHbncToday = hasVisitOnDate(done, "HBNC", asOf);

                for (JsonNode dNode : cfg.path(field)) {
                    int day = dNode.asInt();
                    LocalDate due = b.birthDate.plusDays(day);

                    // Skip HBNC days already covered by recorded scheduleDay or earlier than first registration
                    if (maxRecordedDay >= day) continue;
                    if (due.isBefore(effectiveStart)) continue;
                    if (hasVisitNear(done, "HBNC", due, 2)) continue;
                    if (visitedHbncToday && !due.isAfter(asOf)) continue;
                    if (due.isAfter(asOf.plusDays(10))) continue;

                    out.add(build(b, "HBNC", "HBNC visit - din " + day, hbncNorm, due, asOf, grace));
                    break;
                }
            }

            // 3. CHILD -> Official MoHFW HBYC Schedule (Months 3, 6, 9, 12, 15)
            if ("CHILD".equals(b.type) && b.birthDate != null) {
                for (JsonNode m : cfg.path("hbycMonths")) {
                    int month = m.asInt();
                    LocalDate due = b.birthDate.plusMonths(month);
                    if (due.isBefore(effectiveStart.minusDays(7))) continue;
                    if (due.isAfter(asOf.plusDays(21))) continue;
                    if (hasVisitNear(done, "HBYC", due, 21)) continue;
                    out.add(build(b, "HBYC", "HBYC visit - " + month + " mahine",
                            "MoHFW HBYC norm: Months 3, 6, 9, 12, 15", due, asOf, grace));
                    break;
                }
            }

            // 4. NEWBORN / CHILD -> Official Government of India UIP Immunization Schedule with strict age cutoffs
            if (("NEWBORN".equals(b.type) || "CHILD".equals(b.type)) && b.birthDate != null) {
                int window = cfg.path("immunizationWindowDays").asInt(14);
                long ageDaysNow = Math.max(0, ChronoUnit.DAYS.between(b.birthDate, asOf));

                for (JsonNode dose : cfg.path("immunizationSchedule")) {
                    String code = dose.path("code").asText("");
                    int targetAge = dose.path("ageDays").asInt();
                    int maxAge = dose.path("maxAgeDays").asInt(1825);
                    String norm = dose.path("norm").asText("MoHFW UIP India Schedule");
                    LocalDate due = b.birthDate.plusDays(targetAge);

                    // Respect official UIP upper age eligibility cutoff
                    if (ageDaysNow > maxAge) continue;
                    if (due.isAfter(asOf.plusDays(21))) continue;

                    if ("UIP_BIRTH".equals(code)) {
                        // Already done via IMMUNIZATION visit or HBNC visit mentioning dose_given/bcg_checked?
                        if (isBirthDoseCompleted(done, b.birthDate)) continue;

                        List<String> eligibleBirthDoses = new ArrayList<>();
                        for (JsonNode bd : dose.path("birthDoses")) {
                            if (ageDaysNow <= bd.path("maxAgeDays").asInt(365)) {
                                eligibleBirthDoses.add(bd.path("name").asText());
                            }
                        }
                        if (eligibleBirthDoses.isEmpty()) continue;

                        String vaxList = String.join(", ", eligibleBirthDoses);
                        boolean facilityBirth = "FACILITY".equals(b.deliveryPlace);
                        String taskLabel = facilityBirth
                                ? "Verify hospital birth Teeka: " + vaxList
                                : "Teeka (Birth dose): " + vaxList;
                        String birthNorm = facilityBirth
                                ? norm + " · Usually given at hospital before discharge; confirm & Mark done"
                                : norm;
                        // Avoid false "overdue" badge on a healthy newborn registered after birth within BCG/OPV window
                        LocalDate displayDue = due.isBefore(effectiveStart) ? effectiveStart : due;
                        out.add(build(b, "IMMUNIZATION", taskLabel, birthNorm, displayDue, asOf, grace));
                        break;
                    } else {
                        if (hasImmunizationNear(done, due, window, dose.path("vaccine").asText())) continue;
                        if (due.isBefore(effectiveStart.minusDays(14))) continue;
                        out.add(build(b, "IMMUNIZATION", "Teeka: " + dose.path("vaccine").asText(), norm, due, asOf, grace));
                        break;
                    }
                }
            }

            // 5. ADULT / POSTNATAL >= 30y -> CBAC / NCD Screening
            if (("ADULT".equals(b.type) || "POSTNATAL".equals(b.type))
                    && b.age != null && b.age >= cfg.path("ncdScreeningAgeMin").asInt(30)) {
                int interval = cfg.path("ncdScreeningIntervalDays").asInt(180);
                LocalDate lastScreen = lastVisitDate(done, "NCD");
                LocalDate baseDate = b.createdOn != null ? b.createdOn : asOf;
                LocalDate due = lastScreen == null ? baseDate : lastScreen.plusDays(interval);
                if (!due.isAfter(asOf.plusDays(14))) {
                    out.add(build(b, "NCD", "CBAC / NCD screening due",
                            "MoHFW NPCDCS norm: Adult >=30y screening every 6 months", due, asOf, grace));
                }
            }
        }

        out.sort((a, b) -> b.priority - a.priority);
        return out;
    }

    private DueItem build(Beneficiary b, String kind, String task, String normNote, LocalDate due, LocalDate asOf, int grace) {
        DueItem item = new DueItem(b.id, b.name, b.village, b.type, task, due);
        item.kind = kind;
        item.normNote = normNote;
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

    private LocalDate earliestAnchorDate(Beneficiary b, List<Visit> done, LocalDate fallback) {
        LocalDate earliest = b.createdOn != null ? b.createdOn : fallback;
        for (Visit v : done) {
            if (v.visitDate != null && v.visitDate.isBefore(earliest)) earliest = v.visitDate;
        }
        return earliest;
    }

    private int maxRecordedPregnancyMonth(List<Visit> done) {
        int max = -1;
        for (Visit v : done) {
            if ("ANC".equals(v.kind) && v.pregnancyMonth != null && v.pregnancyMonth > max) {
                max = v.pregnancyMonth;
            }
        }
        return max;
    }

    private int maxRecordedHbncDay(List<Visit> done) {
        int max = -1;
        for (Visit v : done) {
            if ("HBNC".equals(v.kind) && v.scheduleDay != null && v.scheduleDay > max) {
                max = v.scheduleDay;
            }
        }
        return max;
    }

    private boolean hasVisitOnDate(List<Visit> done, String kind, LocalDate date) {
        for (Visit v : done) {
            if (kind.equals(v.kind) && date.equals(v.visitDate)) return true;
        }
        return false;
    }

    private boolean isBirthDoseCompleted(List<Visit> done, LocalDate birthDate) {
        for (Visit v : done) {
            String act = v.actions == null ? "" : v.actions.toLowerCase(Locale.ROOT);
            String raw = v.rawText == null ? "" : v.rawText.toLowerCase(Locale.ROOT);
            boolean mentionsBirthVax = raw.contains("bcg") || raw.contains("opv-0") || raw.contains("opv 0")
                    || raw.contains("hepatitis") || raw.contains("hep b") || raw.contains("birth");
            if ("IMMUNIZATION".equals(v.kind)) {
                if (mentionsBirthVax) return true;
                if (v.visitDate != null && ChronoUnit.DAYS.between(birthDate, v.visitDate) <= 35) return true;
            }
            if ((act.contains("dose_given") || act.contains("bcg_checked"))
                    && v.visitDate != null && ChronoUnit.DAYS.between(birthDate, v.visitDate) <= 35) {
                return true;
            }
        }
        return false;
    }

    private boolean hasImmunizationNear(List<Visit> done, LocalDate due, int windowDays, String vaccineName) {
        String firstToken = vaccineName.split(",")[0].trim().toLowerCase(Locale.ROOT);
        for (Visit v : done) {
            boolean isImm = "IMMUNIZATION".equals(v.kind)
                    || (v.actions != null && v.actions.toLowerCase(Locale.ROOT).contains("dose_given"));
            if (!isImm) continue;
            if (v.rawText != null && v.rawText.toLowerCase(Locale.ROOT).contains(firstToken)) return true;
            if (v.visitDate != null && Math.abs(ChronoUnit.DAYS.between(v.visitDate, due)) <= windowDays) return true;
        }
        return false;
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
