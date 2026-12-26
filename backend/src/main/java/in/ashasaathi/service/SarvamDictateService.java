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
 * Sarvam Dictate (dictate-v1-2026-11-05) clean field-note dictation API.
 * Strips self-corrections, restarts, and filler words while returning both raw `transcript`
 * and finished `text` in a single multipart call to POST https://api.sarvam.ai/v2/dictate.
 */
@Service
public class SarvamDictateService {

    private static final String ENDPOINT = "https://api.sarvam.ai/v2/dictate";

    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public SarvamDictateService(
            @Value("${sarvam.api-key:}") String apiKey,
            @Value("${sarvam.dictate-model:dictate-v1-2026-11-05}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "dictate-v1-2026-11-05" : model.trim();
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }

    public Map<String, Object> dictate(byte[] audioBytes, String filename, String contentType, String languageCode) {
        long startNanos = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "Sarvam Dictate (" + model + ")");
        out.put("model", model);

        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (audioBytes == null || audioBytes.length == 0) {
            out.put("ok", false);
            out.put("error", "Audio clip is empty");
            return out;
        }

        try {
            String boundary = "----AshaDictate" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream baos = new ByteArrayOutputStream();

            addTextField(baos, boundary, "model", model);
            addTextField(baos, boundary, "mode", "codemix");
            if (languageCode != null && !languageCode.isBlank()) {
                addTextField(baos, boundary, "language_code", languageCode.trim());
            }
            addTextField(baos, boundary, "style", "{\"preset\":\"clean\"}");
            addFileField(baos, boundary, "file",
                    (filename == null || filename.isBlank()) ? "recording.webm" : filename,
                    (contentType == null || contentType.isBlank()) ? "audio/webm" : contentType,
                    audioBytes);
            baos.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder(URI.create(ENDPOINT))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(45))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            out.put("httpStatus", res.statusCode());
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));

            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                out.put("ok", false);
                out.put("error", "Dictate HTTP " + res.statusCode() + ": " + truncate(res.body()));
                return out;
            }

            JsonNode root = mapper.readTree(res.body());
            String finished = root.path("text").asText("");
            String raw = root.path("transcript").asText("");
            String finalText = !finished.isBlank() ? finished : raw;
            out.put("ok", true);
            out.put("requestId", root.path("request_id").asText(res.headers().firstValue("x-request-id").orElse("")));
            out.put("model", root.path("model").asText(model));
            out.put("text", finalText);
            out.put("transcript", raw);
            out.put("languageCode", root.path("language_code").asText(languageCode == null ? "hi-IN" : languageCode));
            return out;
        } catch (Exception e) {
            out.put("ok", false);
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
            out.put("error", e.getMessage());
            return out;
        }
    }

    private static void addTextField(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static void addFileField(ByteArrayOutputStream out, String boundary, String name, String filename,
                                     String contentType, byte[] data) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 260 ? s.substring(0, 260) + "…" : s;
    }
}
