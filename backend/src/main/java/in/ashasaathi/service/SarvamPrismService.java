package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Sarvam Prism (System-1 Decision Model) via POST https://api.sarvam.ai/v2/systemone.
 *
 * Strictly NON-CLINICAL intake & data-hygiene router:
 *   1. utterance_kind (choice): visit_log | query | correction
 *   2. mentions_both_mother_and_baby (noul): flags mixed utterances so mother/newborn rows stay separate
 *   3. data_completeness (score): rates whether key visit fields were spoken
 *
 * Per Sarvam Prism docs: never send temperature, max_tokens, or stream (422).
 */
@Service
public class SarvamPrismService {

    private static final String ENDPOINT = "https://api.sarvam.ai/v2/systemone";

    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public SarvamPrismService(@Value("${sarvam.api-key:}") String apiKey,
                              @Value("${sarvam.prism-model:sarvam-prism}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "sarvam-prism" : model.trim();
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }

    public Map<String, Object> evaluateIntake(String utterance) {
        long startNanos = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", model);

        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (utterance == null || utterance.isBlank()) {
            out.put("ok", false);
            out.put("error", "Empty utterance");
            return out;
        }

        try {
            Map<String, Object> qUtteranceKind = new LinkedHashMap<>();
            qUtteranceKind.put("type", "choice");
            qUtteranceKind.put("instructions", "Classify the ASHA worker's Hindi/Marathi/Hinglish/English utterance.");
            Map<String, String> kindCriteria = new LinkedHashMap<>();
            kindCriteria.put("visit_log", "Recording a new registration, home visit, vitals, or symptoms");
            kindCriteria.put("query", "Asking a question about past visits, due lists, or registered families");
            kindCriteria.put("correction", "Correcting a previously entered field value such as name, BP, or weight");
            qUtteranceKind.put("criteria", kindCriteria);

            Map<String, Object> qBoth = new LinkedHashMap<>();
            qBoth.put("type", "noul");
            qBoth.put("instructions", "Does this utterance mention BOTH a mother (or pregnant woman) AND a newborn/baby/child so their records must be kept strictly separate?");

            Map<String, Object> qCompleteness = new LinkedHashMap<>();
            qCompleteness.put("type", "score");
            qCompleteness.put("instructions", "Rate how complete this fieldwork note is (name, visit type, vitals/village).");
            qCompleteness.put("criteria", List.of("very_sparse", "partial", "adequate", "complete"));

            Map<String, Object> questions = new LinkedHashMap<>();
            questions.put("utterance_kind", qUtteranceKind);
            questions.put("mentions_both_mother_and_baby", qBoth);
            questions.put("data_completeness", qCompleteness);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", model);
            payload.put("state", utterance.trim());
            payload.put("questions", questions);

            HttpRequest req = HttpRequest.newBuilder(URI.create(ENDPOINT))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            long latencyMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
            out.put("httpStatus", res.statusCode());
            out.put("latencyMs", latencyMs);

            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                out.put("ok", false);
                out.put("error", "Prism HTTP " + res.statusCode() + ": " + truncate(res.body()));
                return out;
            }

            JsonNode root = mapper.readTree(res.body());
            JsonNode answers = root.path("answers");
            out.put("ok", true);
            out.put("utteranceKind", answers.path("utterance_kind").path("choice").asText("visit_log"));
            out.put("utteranceConfidence", round3(answers.path("utterance_kind").path("confidence").asDouble(0.0)));
            double bothProb = answers.path("mentions_both_mother_and_baby").path("noul").asDouble(0.0);
            out.put("mentionsBothMotherAndBabyProb", round3(bothProb));
            out.put("separationReviewFlag", bothProb >= 0.55);
            out.put("completenessScore", round3(answers.path("data_completeness").path("score").asDouble(0.0)));
            out.put("completenessConfidence", round3(answers.path("data_completeness").path("confidence").asDouble(0.0)));
            out.put("inputTokens", root.path("usage").path("input_tokens").asInt(0));
            out.put("outputTokens", root.path("usage").path("output_tokens").asInt(0));
            return out;
        } catch (Exception e) {
            out.put("ok", false);
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            out.put("error", e.getMessage());
            return out;
        }
    }

    private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 260 ? s.substring(0, 260) + "…" : s;
    }
}
