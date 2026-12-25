package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.dto.Draft;
import in.ashasaathi.dto.Flag;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Danger signs are decided here, by fixed rules read from clinical-rules.json.
 * No model output ever reaches this class. The parser and any AI fallback only
 * supply fields; this is the only place that turns fields into a referral.
 */
@Service
public class RulesEngine {

    private final ObjectMapper mapper = new ObjectMapper();
    private JsonNode root;

    @PostConstruct
    void load() throws Exception {
        try (InputStream in = new ClassPathResource("clinical-rules.json").getInputStream()) {
            root = mapper.readTree(in);
        }
    }

    public String version() {
        return root.path("version").asText("unknown");
    }

    public String disclaimer() {
        return root.path("disclaimer").asText("");
    }

    public List<Flag> evaluate(Draft d) {
        List<Flag> fired = new ArrayList<>();
        for (JsonNode rule : root.path("rules")) {
            if (!appliesTo(rule.path("appliesTo"), d.intent)) continue;
            if (matches(rule.path("when"), d)) {
                fired.add(new Flag(
                        rule.path("id").asText(),
                        rule.path("severity").asText("INFO"),
                        rule.path("hi").asText(),
                        rule.path("en").asText(),
                        rule.path("action").asText(),
                        rule.path("source").asText()));
            }
        }
        fired.sort((a, b) -> rank(b.severity) - rank(a.severity));
        return fired;
    }

    /** appliesTo can be the string "ANY", one intent, or an array of intents. */
    private boolean appliesTo(JsonNode appliesNode, String intent) {
        if (appliesNode.isArray()) {
            for (JsonNode a : appliesNode) {
                String v = a.asText();
                if ("ANY".equals(v) || v.equals(intent)) return true;
            }
            return false;
        }
        String v = appliesNode.asText("ANY");
        return "ANY".equals(v) || v.equals(intent);
    }

    private int rank(String severity) {
        if ("RED".equals(severity)) return 3;
        if ("AMBER".equals(severity)) return 2;
        return 1;
    }

    private boolean matches(JsonNode when, Draft d) {
        if (when.isMissingNode()) return false;

        if (when.has("vital")) {
            Double value = vital(when.path("vital").asText(), d);
            if (value == null) return false;
            double target = when.path("value").asDouble();
            String op = when.path("op").asText(">=");
            return switch (op) {
                case ">=" -> value >= target;
                case ">" -> value > target;
                case "<=" -> value <= target;
                case "<" -> value < target;
                case "==" -> value == target;
                default -> false;
            };
        }

        if (when.has("anyOf")) {
            int need = when.path("minCount").asInt(1);
            int have = 0;
            for (JsonNode code : when.path("anyOf")) {
                if (d.symptoms.contains(code.asText())) have++;
            }
            return have >= need;
        }

        if (when.has("allOf")) {
            for (JsonNode code : when.path("allOf")) {
                String c = code.asText();
                if ("__no_vitals__".equals(c)) {
                    if (d.hasAnyVital()) return false;
                } else if (!d.symptoms.contains(c)) {
                    return false;
                }
            }
            return true;
        }

        return false;
    }

    private Double vital(String name, Draft d) {
        return switch (name) {
            case "bpSys" -> d.bpSys == null ? null : d.bpSys.doubleValue();
            case "bpDia" -> d.bpDia == null ? null : d.bpDia.doubleValue();
            case "tempF" -> d.tempF;
            case "weightKg" -> d.weightKg;
            case "hb" -> d.hb;
            case "sugar" -> d.sugar;
            default -> null;
        };
    }

    /** Highest severity across the fired rules, used to colour the card. */
    public String worstSeverity(List<Flag> flags) {
        String worst = "NONE";
        for (Flag f : flags) {
            if (rank(f.severity) > rank(worst)) worst = f.severity;
        }
        return worst;
    }
}
