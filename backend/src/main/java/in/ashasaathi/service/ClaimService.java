package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.AuditEntry;
import in.ashasaathi.domain.ClaimExport;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.repo.AuditRepository;
import in.ashasaathi.repo.ClaimExportRepository;
import in.ashasaathi.repo.VisitRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

/**
 * Monthly claim sheet built strictly from real persisted visits.
 * Computes both Verified NHM totals and Estimated totals (using indicative state-NHM
 * reference rupee amounts where state orders vary), supports exporting & resetting pending
 * monthly claims once shared with the ANM, and preserves full exported batch history.
 */
@Service
public class ClaimService {

    private final VisitRepository visits;
    private final ClaimExportRepository exports;
    private final AuditRepository audit;
    private final ObjectMapper mapper = new ObjectMapper();
    private JsonNode cfg;

    public ClaimService(VisitRepository visits, ClaimExportRepository exports, AuditRepository audit) {
        this.visits = visits;
        this.exports = exports;
        this.audit = audit;
    }

    @PostConstruct
    void load() throws Exception {
        try (InputStream in = new ClassPathResource("incentives.json").getInputStream()) {
            cfg = mapper.readTree(in);
        }
    }

    public Map<String, Object> monthlySheet(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<Visit> allInMonth = visits.findByVisitDateBetween(from, to);

        List<Visit> pendingVisits = new ArrayList<>();
        List<Visit> exportedVisits = new ArrayList<>();
        for (Visit v : allInMonth) {
            if (v.claimExportId == null) pendingVisits.add(v);
            else exportedVisits.add(v);
        }

        SheetComputation pending = computeSheet(pendingVisits);
        List<ClaimExport> monthExports = exports.findByMonthKeyOrderByExportedAtDescIdDesc(month.toString());

        int exportedVerified = 0;
        int exportedEstimated = 0;
        List<Map<String, Object>> exportRows = new ArrayList<>();
        for (ClaimExport ce : monthExports) {
            exportedVerified += ce.verifiedTotalInr;
            exportedEstimated += ce.estimatedTotalInr;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", ce.id);
            row.put("batchCode", ce.batchCode);
            row.put("monthKey", ce.monthKey);
            row.put("visitCount", ce.visitCount);
            row.put("verifiedTotalInr", ce.verifiedTotalInr);
            row.put("indicativeTotalInr", ce.indicativeTotalInr);
            row.put("estimatedTotalInr", ce.estimatedTotalInr);
            row.put("summary", ce.summary);
            row.put("exportedAt", ce.exportedAt == null ? null : ce.exportedAt.toString());
            exportRows.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("month", month.toString());
        out.put("state", cfg.path("state").asText("UP"));
        out.put("visitsRecorded", pendingVisits.size());
        out.put("totalVisitsInMonth", allInMonth.size());
        out.put("exportedVisitsCount", exportedVisits.size());
        out.put("lines", pending.lines);
        out.put("verifiedTotalInr", pending.verifiedTotal);
        out.put("indicativeTotalInr", pending.indicativeTotal);
        out.put("estimatedTotalInr", pending.verifiedTotal + pending.indicativeTotal);
        out.put("exportedVerifiedTotalInr", exportedVerified);
        out.put("exportedEstimatedTotalInr", exportedEstimated);
        out.put("linesNeedingRateCheck", pending.unverifiedLines);
        out.put("exports", exportRows);
        out.put("note", cfg.path("note").asText(""));
        return out;
    }

    @Transactional
    public Map<String, Object> exportAndReset(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<Visit> allInMonth = visits.findByVisitDateBetween(from, to);

        List<Visit> pendingVisits = new ArrayList<>();
        for (Visit v : allInMonth) {
            if (v.claimExportId == null) pendingVisits.add(v);
        }

        if (pendingVisits.isEmpty()) {
            Map<String, Object> emptyRes = new LinkedHashMap<>();
            emptyRes.put("ok", false);
            emptyRes.put("message", "Is mahine abhi koi naya unexported claim record nahi hai.");
            emptyRes.put("sheet", monthlySheet(month));
            return emptyRes;
        }

        SheetComputation calc = computeSheet(pendingVisits);
        List<ClaimExport> existing = exports.findByMonthKeyOrderByExportedAtDescIdDesc(month.toString());
        String batchCode = String.format("EXP-%s-%02d", month, existing.size() + 1);
        String csvText = buildCsv(month, batchCode, calc);

        List<String> summaryParts = new ArrayList<>();
        for (Map<String, Object> line : calc.lines) {
            summaryParts.add(line.get("label") + " ×" + line.get("count"));
        }
        String summary = summaryParts.isEmpty()
                ? pendingVisits.size() + " visit(s) exported"
                : String.join(" · ", summaryParts);
        if (summary.length() > 1950) summary = summary.substring(0, 1950);

        ClaimExport batch = new ClaimExport();
        batch.monthKey = month.toString();
        batch.batchCode = batchCode;
        batch.visitCount = pendingVisits.size();
        batch.verifiedTotalInr = calc.verifiedTotal;
        batch.indicativeTotalInr = calc.indicativeTotal;
        batch.estimatedTotalInr = calc.verifiedTotal + calc.indicativeTotal;
        batch.summary = summary;
        batch.csvContent = csvText;
        batch.exportedAt = LocalDateTime.now();
        batch = exports.save(batch);

        for (Visit v : pendingVisits) {
            v.claimExportId = batch.id;
            v.claimExportedAt = batch.exportedAt;
        }
        visits.saveAll(pendingVisits);

        audit.save(new AuditEntry("CLAIM_EXPORTED", null,
                "Exported " + batch.batchCode + " (" + batch.visitCount + " visit(s), estimated ₹" + batch.estimatedTotalInr + ")"));

        Map<String, Object> expObj = new LinkedHashMap<>();
        expObj.put("id", batch.id);
        expObj.put("batchCode", batch.batchCode);
        expObj.put("filename", "asha-claim-" + month + "-" + batch.batchCode.toLowerCase(Locale.ROOT) + ".csv");
        expObj.put("visitCount", batch.visitCount);
        expObj.put("verifiedTotalInr", batch.verifiedTotalInr);
        expObj.put("indicativeTotalInr", batch.indicativeTotalInr);
        expObj.put("estimatedTotalInr", batch.estimatedTotalInr);
        expObj.put("summary", batch.summary);
        expObj.put("exportedAt", batch.exportedAt.toString());
        expObj.put("csv", csvText);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("export", expObj);
        out.put("sheet", monthlySheet(month));
        return out;
    }

    public Optional<ClaimExport> findExport(Long id) {
        return exports.findById(id);
    }

    public String csv(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<Visit> pending = new ArrayList<>();
        for (Visit v : visits.findByVisitDateBetween(from, to)) {
            if (v.claimExportId == null) pending.add(v);
        }
        if (pending.isEmpty()) {
            List<ClaimExport> past = exports.findByMonthKeyOrderByExportedAtDescIdDesc(month.toString());
            if (!past.isEmpty() && past.get(0).csvContent != null) {
                return past.get(0).csvContent;
            }
        }
        return buildCsv(month, "PREVIEW-" + month, computeSheet(pending));
    }

    private SheetComputation computeSheet(List<Visit> targetVisits) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Visit v : targetVisits) {
            if (v.incentiveCodes == null || v.incentiveCodes.isBlank()) continue;
            for (String code : v.incentiveCodes.split(",")) {
                String trimmed = code.trim();
                if (!trimmed.isEmpty()) counts.merge(trimmed, 1, Integer::sum);
            }
        }

        List<Map<String, Object>> lines = new ArrayList<>();
        int verifiedTotal = 0;
        int indicativeTotal = 0;
        int unverifiedLines = 0;

        for (JsonNode item : cfg.path("items")) {
            String code = item.path("code").asText();
            int count = counts.getOrDefault(code, 0);
            if (count == 0) continue;

            Map<String, Object> line = new LinkedHashMap<>();
            line.put("code", code);
            line.put("label", item.path("label").asText());
            line.put("count", count);
            boolean verified = item.path("verified").asBoolean(false);
            line.put("rateVerified", verified);

            if (item.path("rateInr").isNumber()) {
                int rate = item.path("rateInr").asInt();
                int amount = rate * count;
                line.put("rateInr", rate);
                line.put("amountInr", amount);
                if (verified) {
                    verifiedTotal += amount;
                } else {
                    indicativeTotal += amount;
                    line.put("note", item.path("source").asText());
                    unverifiedLines++;
                }
            } else {
                line.put("rateInr", null);
                line.put("amountInr", null);
                line.put("note", item.path("source").asText());
                unverifiedLines++;
            }
            lines.add(line);
        }

        return new SheetComputation(lines, verifiedTotal, indicativeTotal, unverifiedLines);
    }

    private String buildCsv(YearMonth month, String batchCode, SheetComputation calc) {
        StringBuilder b = new StringBuilder();
        b.append("ASHA claim sheet,").append(month).append(",Batch,").append(batchCode).append("\n");
        b.append("Activity,Count,Rate (INR),Amount (INR),Rate status\n");
        for (Map<String, Object> line : calc.lines) {
            b.append(escape(String.valueOf(line.get("label")))).append(',')
                    .append(line.get("count")).append(',')
                    .append(line.get("rateInr") == null ? "" : line.get("rateInr")).append(',')
                    .append(line.get("amountInr") == null ? "" : line.get("amountInr")).append(',')
                    .append(Boolean.TRUE.equals(line.get("rateVerified")) ? "verified NHM rate" : "indicative reference — confirm state NHM order")
                    .append('\n');
        }
        int estimated = calc.verifiedTotal + calc.indicativeTotal;
        b.append("Verified NHM total (INR),,,").append(calc.verifiedTotal).append(",\n");
        b.append("Estimated total incl. state-NHM references (INR),,,").append(estimated).append(",\n");
        b.append("\nNote,").append(escape(cfg.path("note").asText(""))).append('\n');
        return b.toString();
    }

    private String escape(String s) {
        return s.contains(",") ? '"' + s.replace("\"", "'") + '"' : s;
    }

    private record SheetComputation(List<Map<String, Object>> lines, int verifiedTotal, int indicativeTotal, int unverifiedLines) {}
}
