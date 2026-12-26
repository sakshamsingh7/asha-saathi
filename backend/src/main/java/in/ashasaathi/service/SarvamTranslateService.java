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
 * Sarvam Mayura (mayura:v1) translation + spoken-form transliteration across 10 Indian languages + English.
 *
 * Powers:
 *   - 10-Indian-language read-back translation before Bulbul v4 Pro TTS
 *   - 1-tap ANM/PHC handover translation in HandoverScreen
 *   - Spoken-form numeral/date normalization (/transliterate, spoken_form=true)
 */
@Service
public class SarvamTranslateService {

    private static final String TRANSLATE_URL = "https://api.sarvam.ai/translate";
    private static final String TRANSLITERATE_URL = "https://api.sarvam.ai/transliterate";

    public static final List<Map<String, String>> SUPPORTED_LANGUAGES = List.of(
            Map.of("code", "hi-IN", "label", "हिन्दी (Hindi)", "defaultSpeaker", "roopa_hi_companion"),
            Map.of("code", "mr-IN", "label", "मराठी (Marathi)", "defaultSpeaker", "mrunal_mr_narration"),
            Map.of("code", "bn-IN", "label", "বাংলা (Bengali)", "defaultSpeaker", "roopa_hi_companion"),
            Map.of("code", "ta-IN", "label", "தமிழ் (Tamil)", "defaultSpeaker", "gokul_ta_narration"),
            Map.of("code", "te-IN", "label", "తెలుగు (Telugu)", "defaultSpeaker", "kavitha_te_narration"),
            Map.of("code", "gu-IN", "label", "ગુજરાતી (Gujarati)", "defaultSpeaker", "roopa_hi_companion"),
            Map.of("code", "kn-IN", "label", "ಕನ್ನಡ (Kannada)", "defaultSpeaker", "suchitra_kn_narration"),
            Map.of("code", "ml-IN", "label", "മലയാളം (Malayalam)", "defaultSpeaker", "roopa_hi_companion"),
            Map.of("code", "pa-IN", "label", "ਪੰਜਾਬੀ (Punjabi)", "defaultSpeaker", "harpreet_pa_narration"),
            Map.of("code", "od-IN", "label", "ଓଡ଼ିଆ (Odia)", "defaultSpeaker", "roopa_hi_companion"),
            Map.of("code", "en-IN", "label", "English (India)", "defaultSpeaker", "aparna_en_companion")
    );

    private static final Set<String> ALLOWED_CODES = Set.of(
            "hi-IN", "mr-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "kn-IN", "ml-IN", "pa-IN", "od-IN", "en-IN"
    );

    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public SarvamTranslateService(
            @Value("${sarvam.api-key:}") String apiKey,
            @Value("${sarvam.translate-model:mayura:v1}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "mayura:v1" : model.trim();
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }

    public static String speakerForLanguage(String langCode, String fallback) {
        for (Map<String, String> l : SUPPORTED_LANGUAGES) {
            if (l.get("code").equals(langCode)) return l.get("defaultSpeaker");
        }
        return (fallback == null || fallback.isBlank()) ? "roopa_hi_companion" : fallback;
    }

    public Map<String, Object> translate(String input, String sourceLang, String targetLang, String mode) {
        long startNanos = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", model);

        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (input == null || input.isBlank()) {
            out.put("ok", false);
            out.put("error", "Input text is empty");
            return out;
        }
        String target = (targetLang == null || !ALLOWED_CODES.contains(targetLang.trim())) ? "hi-IN" : targetLang.trim();
        String source = (sourceLang == null || sourceLang.isBlank() || "auto".equalsIgnoreCase(sourceLang.trim()))
                ? "auto"
                : (ALLOWED_CODES.contains(sourceLang.trim()) ? sourceLang.trim() : "auto");

        // Respect Mayura's 1000-char limit (use sarvam-translate:v1 automatically if longer up to 2000)
        String trimmed = input.trim();
        String activeModel = model;
        if (trimmed.length() > 980 && "mayura:v1".equals(activeModel)) {
            activeModel = "sarvam-translate:v1";
            if ("auto".equals(source)) source = "en-IN";
        }
        if (trimmed.length() > 1980) trimmed = trimmed.substring(0, 1980);

        String activeMode = ("sarvam-translate:v1".equals(activeModel))
                ? "formal"
                : (mode == null || mode.isBlank() ? "formal" : mode.trim());

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("input", trimmed);
            payload.put("source_language_code", source);
            payload.put("target_language_code", target);
            payload.put("model", activeModel);
            payload.put("mode", activeMode);

            HttpRequest req = HttpRequest.newBuilder(URI.create(TRANSLATE_URL))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            out.put("httpStatus", res.statusCode());
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            out.put("model", activeModel);
            out.put("targetLanguageCode", target);

            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                out.put("ok", false);
                out.put("error", "Translate HTTP " + res.statusCode() + ": " + truncate(res.body()));
                return out;
            }
            JsonNode root = mapper.readTree(res.body());
            out.put("ok", true);
            out.put("requestId", root.path("request_id").asText(""));
            out.put("sourceLanguageCode", root.path("source_language_code").asText(source));
            out.put("translatedText", root.path("translated_text").asText(""));
            out.put("recommendedSpeaker", speakerForLanguage(target, "roopa_hi_companion"));
            return out;
        } catch (Exception e) {
            out.put("ok", false);
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            out.put("error", e.getMessage());
            return out;
        }
    }

    public Map<String, Object> transliterateSpoken(String input, String sourceLang, String targetLang, boolean spokenForm) {
        long startNanos = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (input == null || input.isBlank()) {
            out.put("ok", false);
            out.put("error", "Input text is empty");
            return out;
        }
        String src = (sourceLang != null && ALLOWED_CODES.contains(sourceLang.trim())) ? sourceLang.trim() : "hi-IN";
        String tgt = (targetLang != null && ALLOWED_CODES.contains(targetLang.trim())) ? targetLang.trim() : src;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("input", input.trim());
            payload.put("source_language_code", src);
            payload.put("target_language_code", tgt);
            payload.put("spoken_form", spokenForm);

            HttpRequest req = HttpRequest.newBuilder(URI.create(TRANSLITERATE_URL))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(20))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            out.put("httpStatus", res.statusCode());
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                out.put("ok", false);
                out.put("error", "Transliterate HTTP " + res.statusCode() + ": " + truncate(res.body()));
                return out;
            }
            JsonNode root = mapper.readTree(res.body());
            out.put("ok", true);
            out.put("requestId", root.path("request_id").asText(""));
            out.put("transliteratedText", root.path("transliterated_text").asText(""));
            return out;
        } catch (Exception e) {
            out.put("ok", false);
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            out.put("error", e.getMessage());
            return out;
        }
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 260 ? s.substring(0, 260) + "…" : s;
    }
}
