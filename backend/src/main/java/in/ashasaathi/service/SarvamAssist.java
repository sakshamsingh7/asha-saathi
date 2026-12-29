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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Context-aware Sarvam-105B structured extractor for natural Hindi, Marathi & Hinglish fieldwork notes.
 *
 * Receives the compact roster of currently registered beneficiaries from PostgreSQL so it can:
 *   1. Match an existing person cleanly (returning matchedBeneficiaryId), OR
 *   2. Identify a brand-new person to register (beneficiaryName, beneficiaryType, village, age, gender), AND
 *   3. Link a newborn/child to an existing or newly mentioned mother (motherId / motherName) while strictly
 *      keeping mother and baby records separate.
 *
 * Hard safety boundary: NEVER generates diagnosis, treatment, severity, or referral decisions.
 */
@Service
public class SarvamAssist {

    private static final String SYSTEM_PROMPT = """
            You are a strict structured-data extractor for an Indian ASHA community health worker.
            The input may be Hindi (Devanagari or Romanised), Marathi, English, or code-mixed Hinglish.

            You are also given the list of currently registered beneficiaries in the database (may be empty).
            Output ONLY a single compact JSON object, no prose, no markdown fences.
            Include a key ONLY if explicitly stated or unambiguously implied by the utterance.
            NEVER invent or estimate vitals or clinical facts.

            CRITICAL MOTHER vs NEWBORN / CHILD SEPARATION RULE:
            - If the utterance is registering or visiting a NEWBORN or CHILD (e.g., "Neha ne 3 din pehle bete Vivaan ko janm diya",
              "Pooja ke bachche ki visit", "Sunita ka beta 6 mahine ka hai"):
              * Set beneficiaryName to the child's name if stated (e.g., "Vivaan"), or "Baby of <MotherName>" if unnamed.
              * Set beneficiaryType to "NEWBORN" (age <= 42 days) or "CHILD" (> 42 days).
              * Set motherName to the mother's name (e.g., "Neha Sharma"), and set motherId if that mother is in the registered list!
              * Set matchedBeneficiaryId ONLY if THIS exact child/baby already exists in the registered list (NEVER set matchedBeneficiaryId to the mother's ID for a baby visit!).
              * If the utterance also mentions a symptom about the mother during a baby visit, put it ONLY in motherSeparateNote (never in the baby's symptoms).
            - If the utterance is about a pregnant woman / ANC / registration of a woman:
              * Set beneficiaryType to "PREGNANT" and extract beneficiaryName, pregnancyMonth (ONLY if a number is explicitly spoken!), village, age, vitals.
              * STRICT EXISTING-RECORD MATCHING RULE: NEVER set matchedBeneficiaryId just because the village, gender, or surname ("Devi", "Sharma", "Verma", "Kumar") matches an existing row! Set matchedBeneficiaryId ONLY when the EXACT SAME FIRST/GIVEN NAME is spoken in the statement. If the worker says "Sitapur ki Priyanka" and the DB only has "Pooja Devi" in Sitapur, matchedBeneficiaryId MUST be omitted/null and beneficiaryName MUST be "प्रियंका" / "Priyanka"!

            Allowed keys:
            matchedBeneficiaryId (integer, ONLY if exact existing person in DB roster)
            beneficiaryName (string, full clean name in Latin or Devanagari as spoken)
            beneficiaryType (one of: PREGNANT, POSTNATAL, NEWBORN, CHILD, ADULT)
            gender (one of: F, M, OTHER)
            age (integer, age in years for adults/mothers)
            village (string, village/mohalla/locality name if stated)
            mobile (string, 10-digit phone if stated)
            motherId (integer, ONLY if mother exists in DB roster)
            motherName (string, mother's name if this visit/registration is for her newborn or child)
            deliveryPlace (one of: FACILITY, HOME)
            intent (one of: ANC, HBNC, HBYC, TB, FP, NCD, IMMUNIZATION, REGISTER, OTHER)
            pregnancyMonth (integer 1-10, NEVER for NEWBORN/CHILD)
            scheduleDay (integer, newborn/child age in days; convert months*30 if child age in months)
            bpSys, bpDia (integers)
            tempF (number, Fahrenheit; convert Celsius to Fahrenheit if stated in Celsius)
            weightKg (number, convert grams/1000 if stated in grams)
            hb (number, haemoglobin g/dL)
            sugar (number, blood glucose mg/dL)
            symptoms (array of strings, ONLY from: bleeding, severe_headache, blurred_vision,
              swelling, fits, high_fever, upper_abdomen_pain, breathlessness, pallor, dizziness,
              reduced_movement, foul_discharge, not_feeding, weak_cry,
              fast_breathing, yellow_palms_soles, pus_skin, umbilicus_discharge, cold_to_touch,
              cough_2weeks, haemoptysis, weight_loss, night_sweats, chest_pain,
              persistent_vomiting, general_urgent_complaint; map Hindi/Hinglish
              like 'peron me soojan'/'sujan' -> swelling, 'tez bukhar'/'high fever' -> high_fever,
              'pet me dard' -> upper_abdomen_pain, 'seene me dard' -> chest_pain,
              'sir me dard' -> severe_headache, 'lagatar ulti' -> persistent_vomiting)
            actions (array of strings, ONLY from: ifa_given, calcium_given, tt_given, counselled,
              referred, escorted, weighed, bcg_checked, breastfeeding_counselled, registered,
              condom_given, pills_given, iucd_counselled, injectable_given,
              sterilization_counselled, fp_counselled, dose_given)
            otherComplaint (string, concise capture of any other health complaint not in the list above, e.g. back pain, acidity, rash, ear pain)
            motherSeparateNote (string, any symptom/status about the mother mentioned during a baby visit)

            Do not give medical advice. Do not assess severity or urgency. Do not decide whether to refer anyone.
            """;

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public SarvamAssist(@Value("${sarvam.api-key:}") String apiKey,
                        @Value("${sarvam.llm-model:sarvam-105b}") String model,
                        @Value("${sarvam.llm-base-url:https://api.sarvam.ai/v2/chat/completions}") String baseUrl) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "sarvam-105b" : model.trim();
        this.baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "https://api.sarvam.ai/v2/chat/completions" : baseUrl.trim();
    }

    public boolean enabled() { return !apiKey.isEmpty(); }
    public String model() { return model; }

    public String status() {
        return enabled()
                ? "Sarvam-105B active (" + model + "): context-aware family & field extraction. Clinical flags remain 100% deterministic."
                : "Sarvam-105B off (no SARVAM_API_KEY); deterministic rules active.";
    }

    public Optional<ObjectNode> extract(String sentence, String language, List<Beneficiary> roster) {
        if (!enabled() || sentence == null || sentence.isBlank()) return Optional.empty();
        try {
            StringBuilder rosterText = new StringBuilder();
            if (roster == null || roster.isEmpty()) {
                rosterText.append("(Database currently has 0 registered beneficiaries — treat any named person as a new registration.)");
            } else {
                int limit = Math.min(roster.size(), 60);
                for (int i = 0; i < limit; i++) {
                    Beneficiary b = roster.get(i);
                    rosterText.append("[id=").append(b.id).append("] ")
                            .append(b.name).append(" (").append(b.type);
                    if (b.village != null && !b.village.isBlank()) rosterText.append(", village=").append(b.village);
                    if (b.motherId != null) rosterText.append(", motherId=").append(b.motherId);
                    rosterText.append(")\n");
                }
            }

            String userMsg = "Language hint: " + (language == null ? "hi-IN" : language)
                    + "\nRegistered beneficiaries in PostgreSQL:\n" + rosterText
                    + "\nASHA worker statement:\n" + sentence;

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", model);
            payload.put("temperature", 0);
            payload.put("max_tokens", 2048);
            payload.put("response_format", Map.of("type", "json_object"));
            payload.put("messages", List.of(
                    Map.of("role", "system", "content", SYSTEM_PROMPT),
                    Map.of("role", "user", "content", userMsg)
            ));

            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl))
                    .header("api-subscription-key", apiKey)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();

            JsonNode root = mapper.readTree(res.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            String json = stripFence(content);
            if (json.isBlank()) return Optional.empty();

            JsonNode parsed = mapper.readTree(json);
            return parsed.isObject() ? Optional.of((ObjectNode) parsed) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private String stripFence(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            t = firstNewline >= 0 ? t.substring(firstNewline + 1) : t;
            int lastFence = t.lastIndexOf("```");
            if (lastFence >= 0) t = t.substring(0, lastFence);
        }
        return t.trim();
    }
}
