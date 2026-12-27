package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.repo.VisitRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Monthly claim sheet built strictly from real persisted visits.
 * Computes both Verified NHM totals and Estimated totals (using indicative state-NHM
 * reference rupee amounts where state orders vary) so every recorded activity has clear rupee visibility.
 */
@Service
public class ClaimService {

    private final VisitRepository visits;
    private final ObjectMapper mapper = new ObjectMapper();
    private JsonNode cfg;

    public ClaimService(VisitRepository visits) { this.visits = visits; }

    @PostConstruct
    void load() throws Exception {
        try (InputStream in = new ClassPathResource("incentives.json").getInputStream()) {
            cfg = mapper.readTree(in);
        }
    }

    public Map<String, Object> monthlySheet(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<Visit> inMonth = visits.findByVisitDateBetween(from, to);

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Visit v : inMonth) {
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

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("month", month.toString());
        out.put("state", cfg.path("state").asText("UP"));
        out.put("visitsRecorded", inMonth.size());
        out.put("lines", lines);
        out.put("verifiedTotalInr", verifiedTotal);
        out.put("indicativeTotalInr", indicativeTotal);
        out.put("estimatedTotalInr", verifiedTotal + indicativeTotal);
        out.put("linesNeedingRateCheck", unverifiedLines);
        out.put("note", cfg.path("note").asText(""));
        return out;
    }

    public String csv(YearMonth month) {
        Map<String, Object> sheet = monthlySheet(month);
        StringBuilder b = new StringBuilder();
        b.append("ASHA claim sheet,").append(month).append("\n");
        b.append("Activity,Count,Rate (INR),Amount (INR),Rate status\n");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) sheet.get("lines");
        for (Map<String, Object> line : lines) {
            b.append(escape(String.valueOf(line.get("label")))).append(',')
                    .append(line.get("count")).append(',')
                    .append(line.get("rateInr") == null ? "" : line.get("rateInr")).append(',')
                    .append(line.get("amountInr") == null ? "" : line.get("amountInr")).append(',')
                    .append(Boolean.TRUE.equals(line.get("rateVerified")) ? "verified NHM rate" : "indicative reference — confirm state NHM order")
                    .append('\n');
        }
        b.append("Verified NHM total (INR),,,").append(sheet.get("verifiedTotalInr")).append(",\n");
        b.append("Estimated total incl. state-NHM references (INR),,,").append(sheet.get("estimatedTotalInr")).append(",\n");
        b.append("\nNote,").append(escape(String.valueOf(sheet.get("note")))).append('\n');
        return b.toString();
    }

    private String escape(String s) {
        return s.contains(",") ? '"' + s.replace("\"", "'") + '"' : s;
    }
}
