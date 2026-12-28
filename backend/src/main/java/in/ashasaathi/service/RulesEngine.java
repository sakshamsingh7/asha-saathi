package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.dto.Draft;
import in.ashasaathi.dto.Flag;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;

/**
 * Brand-new v2 deterministic clinical danger-sign engine (MoHFW MCP Card / HBNC / NTEP / CBAC).
 *
 * Zero LLM clinical decisions: Sarvam-105B only proposes fields, while this engine evaluates
 * vitals, extracted symptoms, AND a deterministic raw-text safety scan (when the worker hasn't
 * manually edited symptoms away) so critical signs like "high fever" + "peron me soojan"
 * always fire decisive RED / AMBER flags.
 */
@Service
public class RulesEngine {

    private static final Set<String> NEWBORN_ONLY = Set.of(
            "not_feeding", "weak_cry", "fast_breathing", "yellow_palms_soles",
            "pus_skin", "umbilicus_discharge", "cold_to_touch"
    );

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
        if (d == null) return List.of();
        if (d.symptoms == null) d.symptoms = new ArrayList<>();

        // Deterministic raw-text backup scan: catches any spoken/typed danger signs
        // that an LLM might drop, while honoring manual removals when d.edited == true.
        if (!d.edited && d.rawText != null && !d.rawText.isBlank()) {
            boolean isMaternal = "PREGNANT".equals(d.beneficiaryType) || "POSTNATAL".equals(d.beneficiaryType) || "ANC".equals(d.intent);
            for (String code : VoiceParser.scanRawTextSymptoms(d.rawText, d.intent, d.beneficiaryType)) {
                if (isMaternal && NEWBORN_ONLY.contains(code)) continue;
                if (!d.symptoms.contains(code)) {
                    d.symptoms.add(code);
                }
            }
        }

        List<Flag> fired = new ArrayList<>();
        for (JsonNode rule : root.path("rules")) {
            if (!appliesTo(rule.path("appliesTo"), d)) continue;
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

        // Clean hierarchical de-duplication so the worker sees crisp, non-redundant alerts
        Set<String> ids = new HashSet<>();
        for (Flag f : fired) ids.add(f.ruleId);

        fired.removeIf(f ->
                ("BP_HIGH_RED".equals(f.ruleId) && ids.contains("BP_SEVERE_RED"))
                || ("BP_DIA_HIGH_RED".equals(f.ruleId) && ids.contains("BP_DIA_SEVERE_RED"))
                || ("MATERNAL_HIGH_FEVER_SYMPTOM_RED".equals(f.ruleId) && ids.contains("MATERNAL_FEVER_SWELLING_RED"))
                || ("MATERNAL_EDEMA_AMBER".equals(f.ruleId) && (ids.contains("MATERNAL_FEVER_SWELLING_RED") || ids.contains("MATERNAL_PREECLAMPSIA_CLUSTER_RED")))
                || ("MATERNAL_MODERATE_ANAEMIA_AMBER".equals(f.ruleId) && ids.contains("MATERNAL_SEVERE_ANAEMIA_RED"))
                || ("HBNC_LBW_AMBER".equals(f.ruleId) && ids.contains("HBNC_VLBW_RED"))
                || ("NCD_BORDERLINE_SUGAR_AMBER".equals(f.ruleId) && ids.contains("NCD_HIGH_SUGAR_RED"))
                || ("TB_COUGH_2WEEKS_AMBER".equals(f.ruleId) && ids.contains("TB_PRESUMPTIVE_AMBER"))
                || ("MATERNAL_SEVERE_HEADACHE_AMBER".equals(f.ruleId) && ids.contains("MATERNAL_PREECLAMPSIA_CLUSTER_RED"))
                || ("UNMAPPED_URGENT_COMPLAINT_AMBER".equals(f.ruleId) && fired.stream().anyMatch(x -> "RED".equals(x.severity)))
                || ("ANY_MISSING_VITALS".equals(f.ruleId) && fired.stream().anyMatch(x -> "RED".equals(x.severity)))
        );

        fired.sort((a, b) -> rank(b.severity) - rank(a.severity));
        return fired;
    }

    /** Matches either visit intent OR effective beneficiary clinical domain (so REGISTER/OTHER never drops maternal RED flags). */
    private boolean appliesTo(JsonNode appliesNode, Draft d) {
        Set<String> contexts = new HashSet<>();
        if (d.intent != null && !d.intent.isBlank()) contexts.add(d.intent);
        if ("UNKNOWN".equals(d.intent) || d.intent == null || d.intent.isBlank()) contexts.add("OTHER");
        if ("PREGNANT".equals(d.beneficiaryType)) contexts.add("ANC");
        if ("POSTNATAL".equals(d.beneficiaryType)) contexts.add("POSTNATAL");
        if ("NEWBORN".equals(d.beneficiaryType)) contexts.add("HBNC");
        if ("CHILD".equals(d.beneficiaryType)) contexts.add("HBYC");

        if (appliesNode.isArray()) {
            for (JsonNode a : appliesNode) {
                String v = a.asText();
                if ("ANY".equals(v) || contexts.contains(v)) return true;
            }
            return false;
        }
        String v = appliesNode.asText("ANY");
        return "ANY".equals(v) || contexts.contains(v);
    }

    private int rank(String severity) {
        if ("RED".equals(severity)) return 3;
        if ("AMBER".equals(severity)) return 2;
        if ("INFO".equals(severity)) return 1;
        return 0;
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

    public String worstSeverity(List<Flag> flags) {
        String worst = "NONE";
        for (Flag f : flags) {
            if (rank(f.severity) > rank(worst)) worst = f.severity;
        }
        return worst;
    }
}
