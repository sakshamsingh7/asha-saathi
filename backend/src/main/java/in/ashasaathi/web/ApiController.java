package in.ashasaathi.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.domain.AuditEntry;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.dto.Draft;
import in.ashasaathi.dto.DueItem;
import in.ashasaathi.dto.TtsRequest;
import in.ashasaathi.dto.TtsResult;
import in.ashasaathi.repo.AuditRepository;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.VisitRepository;
import in.ashasaathi.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final VoiceParser parser;
    private final ExtractionService extraction;
    private final VisitService visitService;
    private final ScheduleService schedule;
    private final ClaimService claims;
    private final RulesEngine rules;
    private final HistoryService history;
    private final HandoverService handover;
    private final QueryService query;
    private final SpeechToTextService speechToText;
    private final SarvamVoiceService sarvamVoice;
    private final BeneficiaryRepository beneficiaries;
    private final VisitRepository visits;
    private final AuditRepository audit;
    private final ObjectMapper mapper;
    private final String datasourceUrl;

    public ApiController(VoiceParser parser, ExtractionService extraction, VisitService visitService,
                         ScheduleService schedule, ClaimService claims, RulesEngine rules,
                         HistoryService history, HandoverService handover, QueryService query,
                         SpeechToTextService speechToText, SarvamVoiceService sarvamVoice,
                         BeneficiaryRepository beneficiaries, VisitRepository visits,
                         AuditRepository audit, ObjectMapper mapper,
                         @Value("${spring.datasource.url:}") String datasourceUrl) {
        this.parser = parser;
        this.extraction = extraction;
        this.visitService = visitService;
        this.schedule = schedule;
        this.claims = claims;
        this.rules = rules;
        this.history = history;
        this.handover = handover;
        this.query = query;
        this.speechToText = speechToText;
        this.sarvamVoice = sarvamVoice;
        this.beneficiaries = beneficiaries;
        this.visits = visits;
        this.audit = audit;
        this.mapper = mapper;
        this.datasourceUrl = datasourceUrl == null ? "" : datasourceUrl;
    }

    private String dbEngine() {
        if (datasourceUrl.contains("postgresql")) return "PostgreSQL 16 (persistent)";
        if (datasourceUrl.contains("h2:file")) return "H2 File DB (persistent)";
        return "In-memory test DB";
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "up");
        m.put("database", dbEngine());
        m.put("beneficiaries", beneficiaries.count());
        m.put("visits", visits.count());
        m.put("bulbulModel", sarvamVoice.model());
        return m;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("backendUp", true);
        m.put("database", dbEngine());
        m.put("sarvamEnabled", extraction.sarvamAvailable());
        m.put("llmEnabled", extraction.sarvamAvailable());
        m.put("llmProvider", extraction.sarvamAvailable() ? "Sarvam-105B" : "rules-only");
        m.put("cloudSpeechEnabled", speechToText.enabled());
        m.put("speechProvider", speechToText.provider());
        m.put("speechModel", speechToText.model());
        m.put("voiceEnabled", sarvamVoice.enabled());
        m.put("voiceProvider", sarvamVoice.enabled()
                ? "Sarvam Bulbul (" + sarvamVoice.model() + ")"
                : "browser speech fallback (SARVAM_API_KEY not set)");
        m.put("voiceModel", sarvamVoice.model());
        m.put("voiceSpeaker", sarvamVoice.speaker());
        m.put("voiceTimeoutSeconds", sarvamVoice.timeoutSeconds());
        m.put("serverTime", LocalDateTime.now().toString());
        return m;
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("database", dbEngine());
        m.put("rulesVersion", rules.version());
        m.put("disclaimer", rules.disclaimer());
        m.put("sarvamEnabled", extraction.sarvamAvailable());
        m.put("llmEnabled", extraction.sarvamAvailable());
        m.put("llmProvider", extraction.sarvamAvailable() ? "Sarvam-105B" : "rules-only");
        m.put("sarvamStatus", extraction.sarvamStatus());
        m.put("llmStatus", extraction.sarvamStatus());
        m.put("cloudSpeechEnabled", speechToText.enabled());
        m.put("speechProvider", speechToText.provider());
        m.put("speechModel", speechToText.model());
        m.put("voiceEnabled", sarvamVoice.enabled());
        m.put("voiceProvider", sarvamVoice.enabled()
                ? "Sarvam Bulbul (" + sarvamVoice.model() + ")"
                : "browser speech fallback");
        m.put("voiceModel", sarvamVoice.model());
        m.put("voiceSpeaker", sarvamVoice.speaker());
        m.put("voiceLanguage", sarvamVoice.language());
        m.put("voiceMaxChars", SarvamVoiceService.PRO_MAX_CHARS);
        m.put("aiVoiceDisclosure", "AI-generated voice via Sarvam Bulbul v4 Pro (not a human recording).");
        m.put("schedule", schedule.config());
        m.put("languages", List.of("hi-IN", "mr-IN", "en-IN"));
        m.put("useCases", List.of("ANC", "HBNC", "HBYC", "IMMUNIZATION", "TB", "FP", "NCD", "REGISTER"));
        return m;
    }

    @PostMapping("/parse")
    public Draft parse(@RequestBody Map<String, Object> body) {
        String text = (String) body.get("text");
        String language = (String) body.get("language");
        boolean useSarvam = Boolean.TRUE.equals(body.get("useSarvam"));
        List<Beneficiary> roster = beneficiaries.findAllByOrderByIdDesc();
        Draft d = parser.parse(text, language, roster);
        extraction.enhance(d, useSarvam, roster);
        return visitService.preview(d);
    }

    @PostMapping("/parse/correct")
    public Draft correct(@RequestBody Map<String, Object> body) {
        Draft existing = mapper.convertValue(body.get("draft"), Draft.class);
        String correctionText = (String) body.get("correctionText");
        Draft corrected = parser.applyCorrection(existing, correctionText, beneficiaries.findAllByOrderByIdDesc());
        return visitService.preview(corrected);
    }

    @PostMapping("/preview")
    public Draft preview(@RequestBody Draft draft) {
        draft.edited = true;
        return visitService.preview(draft);
    }

    @PostMapping("/visits")
    public Visit save(@RequestBody Draft draft) {
        return visitService.confirm(draft);
    }

    @GetMapping("/visits")
    public List<Visit> allVisits() { return visits.findAllByOrderByVisitDateDescIdDesc(); }

    @DeleteMapping("/visits/{id}")
    public ResponseEntity<?> deleteVisit(@PathVariable Long id) {
        return visitService.deleteVisit(id)
                ? ResponseEntity.ok(Map.of("deleted", id))
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/beneficiaries")
    public List<Beneficiary> allBeneficiaries() { return beneficiaries.findAllByOrderByIdDesc(); }

    @PostMapping("/beneficiaries")
    public ResponseEntity<?> addBeneficiary(@RequestBody Beneficiary b) {
        if (b.name == null || b.name.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Beneficiary name is required"));
        }
        b.name = b.name.trim();
        if (b.type == null || b.type.isBlank()) b.type = "ADULT";
        if (b.createdOn == null) b.createdOn = LocalDate.now();
        b.updatedAt = LocalDateTime.now();
        if ("PREGNANT".equals(b.type) && b.lmp != null && b.edd == null) {
            b.edd = b.lmp.plusDays(280);
        }
        Beneficiary saved = beneficiaries.save(b);
        audit.save(new AuditEntry("BENEFICIARY_ADDED_MANUALLY", null,
                saved.name + " (" + saved.type + ", id=" + saved.id + ")"
                + (saved.motherId != null ? " linked to motherId=" + saved.motherId : "")));
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/beneficiaries/{id}")
    public ResponseEntity<?> updateBeneficiary(@PathVariable Long id, @RequestBody Map<String, Object> patch) {
        Optional<Beneficiary> opt = beneficiaries.findById(id);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Beneficiary b = opt.get();
        if (patch.containsKey("name") && patch.get("name") != null && !String.valueOf(patch.get("name")).isBlank()) {
            b.name = String.valueOf(patch.get("name")).trim();
        }
        if (patch.containsKey("type") && patch.get("type") != null && !String.valueOf(patch.get("type")).isBlank()) {
            b.type = String.valueOf(patch.get("type")).trim().toUpperCase(Locale.ROOT);
        }
        if (patch.containsKey("gender")) b.gender = strOrNull(patch.get("gender"));
        if (patch.containsKey("age")) b.age = toInt(patch.get("age"));
        if (patch.containsKey("village")) b.village = strOrNull(patch.get("village"));
        if (patch.containsKey("mobile")) b.mobile = strOrNull(patch.get("mobile"));
        if (patch.containsKey("motherId")) {
            Long nextMother = toLong(patch.get("motherId"));
            if (nextMother == null || !nextMother.equals(b.id)) b.motherId = nextMother;
        }
        if (patch.containsKey("householdNotes")) b.householdNotes = strOrNull(patch.get("householdNotes"));
        if (patch.containsKey("highRisk") && patch.get("highRisk") != null) {
            b.highRisk = Boolean.parseBoolean(String.valueOf(patch.get("highRisk")));
            if (!b.highRisk) b.highRiskReason = null;
        }
        b.updatedAt = LocalDateTime.now();
        Beneficiary saved = beneficiaries.save(b);
        audit.save(new AuditEntry("BENEFICIARY_UPDATED", null,
                saved.name + " (id=" + saved.id + ", " + saved.type + ") updated"));
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/beneficiaries/{id}")
    public ResponseEntity<?> deleteBeneficiary(@PathVariable Long id) {
        Optional<Beneficiary> opt = beneficiaries.findById(id);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Beneficiary b = opt.get();
        for (Beneficiary child : beneficiaries.findByMotherId(id)) {
            child.motherId = null;
            beneficiaries.save(child);
        }
        List<Visit> bVisits = visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(id);
        visits.deleteAll(bVisits);
        beneficiaries.deleteById(id);
        audit.save(new AuditEntry("BENEFICIARY_DELETED", null,
                b.name + " (id=" + id + ") and " + bVisits.size() + " visit(s) removed"));
        return ResponseEntity.ok(Map.of("deleted", id));
    }

    @GetMapping("/beneficiaries/{id}/history")
    public ResponseEntity<?> beneficiaryHistory(@PathVariable Long id) {
        try { return ResponseEntity.ok(history.history(id)); }
        catch (NoSuchElementException e) { return ResponseEntity.notFound().build(); }
    }

    @GetMapping("/due")
    public List<DueItem> due(@RequestParam(required = false) String date) {
        LocalDate asOf = date == null ? LocalDate.now() : LocalDate.parse(date);
        return schedule.dueList(asOf);
    }

    @PostMapping("/due/complete")
    public Visit completeFollowUp(@RequestBody Map<String, Object> body) {
        Long beneficiaryId = Long.valueOf(String.valueOf(body.get("beneficiaryId")));
        String kind = (String) body.get("kind");
        String note = (String) body.get("note");
        return visitService.markFollowUpComplete(beneficiaryId, kind, note);
    }

    @GetMapping("/high-risk")
    public List<Beneficiary> highRisk() { return beneficiaries.findByHighRiskTrue(); }

    @GetMapping("/handover/{visitId}")
    public ResponseEntity<?> handoverSummary(@PathVariable Long visitId) {
        try { return ResponseEntity.ok(handover.build(visitId)); }
        catch (NoSuchElementException e) { return ResponseEntity.notFound().build(); }
    }

    @GetMapping("/claims")
    public Map<String, Object> claims(@RequestParam(required = false) String month) {
        YearMonth ym = month == null ? YearMonth.now() : YearMonth.parse(month);
        return claims.monthlySheet(ym);
    }

    @GetMapping(value = "/claims/export.csv", produces = "text/csv")
    public ResponseEntity<String> exportCsv(@RequestParam(required = false) String month) {
        YearMonth ym = month == null ? YearMonth.now() : YearMonth.parse(month);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=asha-claim-" + ym + ".csv")
                .contentType(MediaType.valueOf("text/csv"))
                .body(claims.csv(ym));
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody Map<String, String> body) {
        return query.ask(body.get("question"));
    }

    @GetMapping("/audit")
    public List<AuditEntry> auditTrail() { return audit.findTop50ByOrderByIdDesc(); }

    @PostMapping("/transcribe")
    public Map<String, Object> transcribe(@RequestParam("audio") MultipartFile audio,
                                          @RequestParam(value = "language", required = false) String language) throws Exception {
        List<String> dynamicTerms = new ArrayList<>();
        for (Beneficiary b : beneficiaries.findAllByOrderByIdDesc()) {
            if (b.name != null && !b.name.isBlank()) dynamicTerms.add(b.name);
            if (b.village != null && !b.village.isBlank()) dynamicTerms.add(b.village);
        }
        return speechToText.transcribeDetailed(
                audio.getBytes(),
                audio.getOriginalFilename(),
                audio.getContentType() == null ? "audio/webm" : audio.getContentType(),
                language,
                dynamicTerms
        );
    }

    @PostMapping("/speak")
    public TtsResult speak(@RequestBody TtsRequest req) {
        return sarvamVoice.synthesize(req);
    }

    private static String strOrNull(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
    private static Integer toInt(Object o) {
        if (o == null || String.valueOf(o).isBlank()) return null;
        try { return Integer.valueOf(String.valueOf(o)); } catch (Exception e) { return null; }
    }
    private static Long toLong(Object o) {
        if (o == null || String.valueOf(o).isBlank()) return null;
        try { return Long.valueOf(String.valueOf(o)); } catch (Exception e) { return null; }
    }
}
