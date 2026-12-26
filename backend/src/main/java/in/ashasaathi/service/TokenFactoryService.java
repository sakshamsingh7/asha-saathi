package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import in.ashasaathi.domain.Beneficiary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Sarvam Token Factory open-weight model service (serverless, e.g. deepseekv4.1-flash-1214 or qwen38-27b).
 *
 * Two real workflows in ASHA Saathi Voice Lab:
 *   1. Bulbul Expressive Script Coach: rewrites a plain Hindi/regional ASHA message into a <=480 char
 *      natural Devanagari script using ONLY the 12 official Bulbul v4 Pro tags.
 *   2. Extraction Model Arena: benchmarks Token Factory open-weight extraction side-by-side against
 *      Sarvam-105B on the exact same spoken visit utterance (latency + structured JSON comparison).
 */
@Service
public class TokenFactoryService {

    private static final String COACH_SYSTEM_PROMPT = """
            You are a Hindi/Indic voice script editor for an Indian ASHA community health worker app.
            Rewrite the user's message so it sounds warm, calm, respectful, and crystal clear when spoken aloud by a TTS voice.
            STRICT RULES:
            - Output ONLY the final rewritten spoken script (no markdown, no explanation, no quotes).
            - Keep the final script strictly under 460 characters.
            - Use ONLY these official expressive tags when appropriate (do NOT invent other tags):
              Emotion tags: <happy>, <sad>, <angry>, <fear>, <confused>, <whisper>, <shout> (close early with </tag>).
              Sound tags: [LAUGH], [SIGH] (avoid theatrical drama for clinical alerts; keep health guidance calm and reassuring).
            - Write numbers cleanly for Indian speech (e.g., 120 बटा 80, 98.4 डिग्री, 3.1 किलो).
            - Never invent medical diagnoses or prescriptions.
            """;

    private static final String ARENA_EXTRACT_PROMPT = """
            Extract structured JSON from an Indian ASHA worker's visit note.
            Return ONLY compact JSON with keys present only when stated:
            beneficiaryName, beneficiaryType (PREGNANT|POSTNATAL|NEWBORN|CHILD|ADULT), motherName,
            village, intent (ANC|HBNC|HBYC|TB|FP|NCD|IMMUNIZATION|REGISTER|OTHER),
            pregnancyMonth, scheduleDay, bpSys, bpDia, tempF, weightKg, hb, sugar, symptoms (string array).
            Never include diagnosis or clinical severity.
            """;

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final SarvamAssist sarvam105b;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public TokenFactoryService(
            @Value("${sarvam.api-key:}") String apiKey,
            @Value("${sarvam.token-factory-model:deepseekv4.1-flash-1214}") String model,
            @Value("${sarvam.llm-base-url:https://api.sarvam.ai/v2/chat/completions}") String baseUrl,
            SarvamAssist sarvam105b) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "deepseekv4.1-flash-1214" : model.trim();
        this.baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "https://api.sarvam.ai/v2/chat/completions" : baseUrl.trim();
        this.sarvam105b = sarvam105b;
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }

    public Map<String, Object> coachScript(String rawText, String toneGoal, String chosenModel) {
        long startNanos = System.nanoTime();
        String activeModel = (chosenModel == null || chosenModel.isBlank()) ? model : chosenModel.trim();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", activeModel);

        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (rawText == null || rawText.isBlank()) {
            out.put("ok", false);
            out.put("error", "Please enter text to coach.");
            return out;
        }

        String userPrompt = "Tone goal: " + (toneGoal == null || toneGoal.isBlank() ? "Warm, calm ASHA field confirmation" : toneGoal)
                + "\nOriginal text:\n" + rawText.trim();

        Map<String, Object> call = chat(activeModel, COACH_SYSTEM_PROMPT, userPrompt, 512, 0.3);
        call.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
        if (Boolean.TRUE.equals(call.get("ok"))) {
            String script = String.valueOf(call.get("content")).trim();
            SarvamVoiceService.TagInspection check = SarvamVoiceService.inspectTags(script);
            call.put("script", script);
            call.put("charCount", script.length());
            call.put("tagWarnings", check.warnings);
            call.put("emotionTags", check.emotionTags);
            call.put("soundTags", check.soundTags);
        }
        return call;
    }

    public Map<String, Object> compareWithSarvam105B(String utterance, String language, List<Beneficiary> roster, String tfModel) {
        String activeTfModel = (tfModel == null || tfModel.isBlank()) ? model : tfModel.trim();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("utterance", utterance);
        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }

        // Run Sarvam-105B
        long t1 = System.nanoTime();
        Optional<ObjectNode> s105 = sarvam105b.extract(utterance, language, roster);
        long ms105 = Math.max(1L, (System.nanoTime() - t1) / 1_000_000L);
        Map<String, Object> sarvamRes = new LinkedHashMap<>();
        sarvamRes.put("model", "sarvam-105b");
        sarvamRes.put("ok", s105.isPresent());
        sarvamRes.put("latencyMs", ms105);
        sarvamRes.put("extracted", s105.orElse(null));

        // Run Token Factory open-weight model
        long t2 = System.nanoTime();
        Map<String, Object> tfCall = chat(activeTfModel, ARENA_EXTRACT_PROMPT, utterance, 512, 0.0);
        long msTf = Math.max(1L, (System.nanoTime() - t2) / 1_000_000L);
        Map<String, Object> tfRes = new LinkedHashMap<>();
        tfRes.put("model", activeTfModel);
        tfRes.put("ok", Boolean.TRUE.equals(tfCall.get("ok")));
        tfRes.put("latencyMs", msTf);
        tfRes.put("httpStatus", tfCall.get("httpStatus"));
        if (Boolean.TRUE.equals(tfCall.get("ok"))) {
            String raw = String.valueOf(tfCall.get("content"));
            tfRes.put("extracted", tryParseJson(raw));
            tfRes.put("rawContent", raw);
        } else {
            tfRes.put("error", tfCall.get("error"));
        }

        out.put("ok", true);
        out.put("sarvam105b", sarvamRes);
        out.put("tokenFactory", tfRes);
        return out;
    }

    private Map<String, Object> chat(String chosenModel, String sysPrompt, String userPrompt, int maxTokens, double temp) {
        Map<String, Object> resMap = new LinkedHashMap<>();
        resMap.put("model", chosenModel);
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", chosenModel);
            body.put("temperature", temp);
            body.put("max_tokens", maxTokens);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", sysPrompt),
                    Map.of("role", "user", "content", userPrompt)
            ));

            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            resMap.put("httpStatus", res.statusCode());
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                resMap.put("ok", false);
                resMap.put("error", "Token Factory HTTP " + res.statusCode() + ": " + truncate(res.body()));
                return resMap;
            }

            JsonNode root = mapper.readTree(res.body());
            JsonNode msg = root.path("choices").path(0).path("message");
            String content = msg.path("content").asText("");
            if (content.isBlank()) content = msg.path("reasoning_content").asText("");
            content = content.replaceAll("(?s)<think>.*?</think>", "").trim();
            resMap.put("ok", !content.isBlank());
            resMap.put("content", content);
            resMap.put("usage", root.path("usage"));
            return resMap;
        } catch (Exception e) {
            resMap.put("ok", false);
            resMap.put("error", e.getMessage());
            return resMap;
        }
    }

    private JsonNode tryParseJson(String text) {
        if (text == null) return null;
        String clean = text.replaceAll("(?s)```(?:json)?", "").replace("```", "").trim();
        int s = clean.indexOf('{');
        int e = clean.lastIndexOf('}');
        if (s < 0 || e <= s) return null;
        try { return mapper.readTree(clean.substring(s, e + 1)); }
        catch (Exception ignored) { return null; }
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 260 ? s.substring(0, 260) + "…" : s;
    }
}
