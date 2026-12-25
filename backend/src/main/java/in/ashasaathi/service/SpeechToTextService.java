package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * Sarvam Saaras v4 speech-to-text service.
 * Dynamically merges clinical ASHA terms with live registered beneficiary & village names from PostgreSQL
 * (up to Saaras v4's 50-keyterm limit) so real families are transcribed accurately.
 */
@Service
public class SpeechToTextService {

    private static final List<String> BASE_CLINICAL_KEYTERMS = List.of(
            "ANC", "HBNC", "HBYC", "BP", "Hb", "IFA", "BCG", "OPV", "ANM", "PHC", "CHC", "ASHA", "CBAC",
            "garbhvati", "navjat", "shishu", "teeka", "bukhar", "vajan", "sugar"
    );

    private final String apiKey;
    private final String model;
    private final String mode;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public SpeechToTextService(@Value("${sarvam.api-key:}") String apiKey,
                               @Value("${sarvam.stt-model:saaras:v4}") String model,
                               @Value("${sarvam.stt-mode:codemix}") String mode) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "saaras:v4" : model.trim();
        this.mode = (mode == null || mode.isBlank()) ? "codemix" : mode.trim();
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }
    public String mode() { return mode; }
    public String provider() {
        return enabled() ? "Sarvam Saaras v4 (" + mode + ")" : "browser/manual fallback (SARVAM_API_KEY not set)";
    }

    public Map<String, Object> transcribeDetailed(byte[] audio, String filename, String mimeType,
                                                  String languageHint, List<String> dynamicTerms) {
        long start = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", provider());
        out.put("model", model);
        out.put("mode", mode);

        if (!enabled()) {
            out.put("ok", false);
            out.put("errorCode", "NOT_CONFIGURED");
            out.put("message", "SARVAM_API_KEY is not configured. Use browser mic or type the visit.");
            return out;
        }
        if (audio == null || audio.length == 0) {
            out.put("ok", false);
            out.put("errorCode", "EMPTY_AUDIO");
            out.put("message", "Recorded audio clip was empty. Please speak clearly and try again.");
            return out;
        }
        if (audio.length > 10 * 1024 * 1024) {
            out.put("ok", false);
            out.put("errorCode", "FILE_TOO_LARGE");
            out.put("message", "Audio exceeds 10 MB limit. Saaras REST supports clips up to 30 seconds.");
            return out;
        }

        try {
            LinkedHashSet<String> keyterms = new LinkedHashSet<>(BASE_CLINICAL_KEYTERMS);
            if (dynamicTerms != null) {
                for (String t : dynamicTerms) {
                    if (t != null && !t.isBlank() && keyterms.size() < 50) {
                        keyterms.add(t.trim());
                    }
                }
            }

            String boundary = "----ASHA" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            addField(body, boundary, "model", model);
            addField(body, boundary, "mode", mode);
            if (languageHint != null && !languageHint.isBlank() && !"unknown".equalsIgnoreCase(languageHint)) {
                addField(body, boundary, "language_code", languageHint.trim());
            }
            if (model.startsWith("saaras:v4")) {
                addField(body, boundary, "keyterms", mapper.writeValueAsString(new ArrayList<>(keyterms)));
            }
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + safeFilename(filename)
                    + "\"\r\nContent-Type: " + safeMime(mimeType) + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(audio);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.sarvam.ai/speech-to-text"))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(45))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            out.put("httpStatus", res.statusCode());
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - start) / 1_000_000L));

            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                out.put("ok", false);
                out.put("errorCode", res.statusCode() == 403 ? "INVALID_API_KEY" : "HTTP_" + res.statusCode());
                out.put("message", res.statusCode() == 403
                        ? "Sarvam API key rejected (HTTP 403). Check SARVAM_API_KEY."
                        : "Saaras v4 transcription failed (HTTP " + res.statusCode() + "). Browser mic or text entry remains available.");
                return out;
            }

            JsonNode root = mapper.readTree(res.body());
            String transcript = root.path("transcript").asText("").trim();
            out.put("requestId", root.path("request_id").asText(null));
            out.put("detectedLanguage", root.path("language_code").asText(null));
            if (!root.path("language_probability").isMissingNode() && !root.path("language_probability").isNull()) {
                out.put("languageProbability", root.path("language_probability").asDouble());
            }
            out.put("transcript", transcript);
            out.put("ok", !transcript.isBlank());
            if (transcript.isBlank()) {
                out.put("message", "Saaras v4 heard silence or unclear audio. Please speak closer to the mic.");
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            out.put("ok", false);
            out.put("message", "Transcription interrupted.");
            return out;
        } catch (Exception e) {
            out.put("ok", false);
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - start) / 1_000_000L));
            out.put("message", "Transcription error (" + e.getClass().getSimpleName() + "). Try again or switch to browser mic.");
            return out;
        }
    }

    public String transcribe(byte[] audio, String filename, String mimeType) {
        Map<String, Object> res = transcribeDetailed(audio, filename, mimeType, null, List.of());
        return Boolean.TRUE.equals(res.get("ok")) ? (String) res.get("transcript") : null;
    }

    private void addField(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }
    private String safeFilename(String s) { return (s == null || s.isBlank() ? "voice.webm" : s.replaceAll("[^A-Za-z0-9._-]", "_")); }
    private String safeMime(String s) { return s != null && s.matches("[A-Za-z0-9.+-]+/[A-Za-z0-9.+-]+") ? s : "audio/webm"; }
}
