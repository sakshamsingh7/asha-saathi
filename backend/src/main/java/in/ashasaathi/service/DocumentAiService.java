package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.dto.Draft;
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
 * Sarvam Document AI (sarvam-vision-v1) MCP Card / Lab Slip Extractor.
 *
 * Asynchronous job workflow per official Sarvam Document AI docs:
 *   1. POST https://api.sarvam.ai/doc-ai/v1/job/extract (multipart file + inline schema + model=sarvam-vision-v1)
 *   2. Poll GET https://api.sarvam.ai/doc-ai/v1/job/{job_id}/status until completed/partially_completed/failed/rejected
 *   3. GET https://api.sarvam.ai/doc-ai/v1/job/{job_id}/results -> returns structured JSON + field confidence annotations
 *
 * Extracted fields are mapped into a Draft and passed through deterministic RulesEngine for worker confirmation.
 */
@Service
public class DocumentAiService {

    private static final String BASE = "https://api.sarvam.ai/doc-ai/v1/job";

    private static final String MCP_CARD_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "beneficiaryName": {"type": "string", "description": "Full name of the mother, patient, or child on the MCP card or lab slip"},
                "beneficiaryType": {"type": "string", "enum": ["PREGNANT", "POSTNATAL", "NEWBORN", "CHILD", "ADULT"], "description": "Category of beneficiary"},
                "motherName": {"type": "string", "description": "Mother's name if the document is for a newborn or child"},
                "village": {"type": "string", "description": "Village, ward, or address written on the slip"},
                "intent": {"type": "string", "enum": ["ANC", "HBNC", "HBYC", "IMMUNIZATION", "NCD", "TB", "REGISTER", "OTHER"], "description": "Type of visit or record"},
                "age": {"type": "integer", "description": "Age in years if stated"},
                "pregnancyMonth": {"type": "integer", "description": "Month of pregnancy (1-10) if stated"},
                "scheduleDay": {"type": "integer", "description": "Newborn age in days if stated"},
                "bpSys": {"type": "integer", "description": "Systolic blood pressure (mmHg)"},
                "bpDia": {"type": "integer", "description": "Diastolic blood pressure (mmHg)"},
                "weightKg": {"type": "number", "description": "Weight in kilograms"},
                "tempF": {"type": "number", "description": "Body temperature in Fahrenheit"},
                "hb": {"type": "number", "description": "Haemoglobin value in g/dL"},
                "sugar": {"type": "number", "description": "Blood sugar value in mg/dL"},
                "summaryNotes": {"type": "string", "description": "Short transcription of key handwritten or printed clinical observations"}
              }
            }
            """;

    private final String apiKey;
    private final String model;
    private final ExtractionService extraction;
    private final VisitService visitService;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public DocumentAiService(
            @Value("${sarvam.api-key:}") String apiKey,
            @Value("${sarvam.doc-ai-model:sarvam-vision-v1}") String model,
            ExtractionService extraction,
            VisitService visitService) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "sarvam-vision-v1" : model.trim();
        this.extraction = extraction;
        this.visitService = visitService;
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return model; }

    public Map<String, Object> extractCard(byte[] fileBytes, String filename, String contentType,
                                           String language, List<Beneficiary> roster) {
        long startNanos = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", model);

        if (!enabled()) {
            out.put("ok", false);
            out.put("error", "SARVAM_API_KEY not configured");
            return out;
        }
        if (fileBytes == null || fileBytes.length == 0) {
            out.put("ok", false);
            out.put("error", "Uploaded document is empty");
            return out;
        }

        try {
            // Step 1: Submit Extract job
            String boundary = "----AshaDocAi" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            addTextField(baos, boundary, "model", model);
            addTextField(baos, boundary, "mode", "basic");
            addTextField(baos, boundary, "output_format", "json");
            addTextField(baos, boundary, "language", (language == null || language.isBlank()) ? "indic" : language.trim());
            addTextField(baos, boundary, "schema", MCP_CARD_SCHEMA.trim());
            addFileField(baos, boundary, "file",
                    (filename == null || filename.isBlank()) ? "mcp-card.jpg" : filename,
                    (contentType == null || contentType.isBlank()) ? "image/jpeg" : contentType,
                    fileBytes);
            baos.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest submitReq = HttpRequest.newBuilder(URI.create(BASE + "/extract"))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
                    .build();

            HttpResponse<String> submitRes = http.send(submitReq, HttpResponse.BodyHandlers.ofString());
            if (submitRes.statusCode() < 200 || submitRes.statusCode() >= 300) {
                out.put("ok", false);
                out.put("httpStatus", submitRes.statusCode());
                out.put("error", "Document AI submit HTTP " + submitRes.statusCode() + ": " + truncate(submitRes.body()));
                return out;
            }

            JsonNode submitJson = mapper.readTree(submitRes.body());
            String jobId = submitJson.path("job_id").asText("");
            String status = submitJson.path("status").asText("pending");
            out.put("jobId", jobId);

            if (jobId.isBlank()) {
                out.put("ok", false);
                out.put("error", "Document AI did not return a job_id");
                return out;
            }

            // Step 2: Poll job status up to ~45 seconds
            int attempts = 0;
            while (("pending".equalsIgnoreCase(status) || "processing".equalsIgnoreCase(status)
                    || "running".equalsIgnoreCase(status) || "queued".equalsIgnoreCase(status)) && attempts < 22) {
                Thread.sleep(2000L);
                attempts++;
                HttpRequest statusReq = HttpRequest.newBuilder(URI.create(BASE + "/" + jobId + "/status"))
                        .header("api-subscription-key", apiKey)
                        .timeout(Duration.ofSeconds(15))
                        .GET()
                        .build();
                HttpResponse<String> statusRes = http.send(statusReq, HttpResponse.BodyHandlers.ofString());
                if (statusRes.statusCode() >= 200 && statusRes.statusCode() < 300) {
                    status = mapper.readTree(statusRes.body()).path("status").asText(status);
                }
            }

            out.put("jobStatus", status);
            if (!"completed".equalsIgnoreCase(status) && !"partially_completed".equalsIgnoreCase(status)) {
                out.put("ok", false);
                out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));
                out.put("error", "Document AI job ended with status: " + status);
                return out;
            }

            // Step 3: Fetch extracted JSON + confidence annotations
            HttpRequest resReq = HttpRequest.newBuilder(URI.create(BASE + "/" + jobId + "/results"))
                    .header("api-subscription-key", apiKey)
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<String> resRes = http.send(resReq, HttpResponse.BodyHandlers.ofString());
            out.put("httpStatus", resRes.statusCode());
            out.put("latencyMs", Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L));

            if (resRes.statusCode() < 200 || resRes.statusCode() >= 300) {
                out.put("ok", false);
                out.put("error", "Document AI results HTTP " + resRes.statusCode() + ": " + truncate(resRes.body()));
                return out;
            }

            JsonNode resJson = mapper.readTree(resRes.body());
            JsonNode extractedNode = resJson.path("result");
            out.put("ok", true);
            out.put("extracted", extractedNode);
            out.put("annotations", resJson.path("annotations"));

            // Convert extracted JSON into a rules-evaluated Draft ready for worker confirmation
            Draft draft = new Draft();
            draft.language = (language == null || language.isBlank()) ? "hi-IN" : language;
            draft.rawText = "[Document AI Scan: " + (filename == null ? "card" : filename) + "] "
                    + extractedNode.path("summaryNotes").asText("");
            draft.confidence = 0.85;
            if (extractedNode.isObject()) {
                extraction.applyExtractedJson(draft, (ObjectNode) extractedNode, true, roster);
            }
            draft.notes.add("Pre-filled from Sarvam Document AI (" + model + ", job " + jobId + "). Verify every value before saving.");
            out.put("draft", visitService.preview(draft));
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
