package in.ashasaathi.service;

import in.ashasaathi.domain.BetaEvalRun;
import in.ashasaathi.dto.TtsRequest;
import in.ashasaathi.dto.TtsResult;
import in.ashasaathi.repo.BetaEvalRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class BetaLabService {

    private final SarvamVoiceService voice;
    private final BetaEvalRepository repo;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);

    public BetaLabService(SarvamVoiceService voice, BetaEvalRepository repo) {
        this.voice = voice;
        this.repo = repo;
    }

    public List<Map<String, Object>> compareSpeakers(String text, String languageCode, List<String> speakers,
                                                     Double pace, Double pitch, Double loudness,
                                                     Integer sampleRate, String codec, String deliveryMode) {
        List<String> cleanSpeakers = (speakers == null ? List.<String>of() : speakers).stream()
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .limit(3)
                .toList();
        if (cleanSpeakers.isEmpty()) {
            cleanSpeakers = List.of("roopa_hi_companion", "aparna_hi_customer");
        }

        List<CompletableFuture<Map<String, Object>>> futures = cleanSpeakers.stream()
                .map(spk -> CompletableFuture.supplyAsync(() -> {
                    TtsRequest req = new TtsRequest();
                    req.text = text;
                    req.languageCode = languageCode;
                    req.speaker = spk;
                    req.pace = pace;
                    req.pitch = pitch;
                    req.loudness = loudness;
                    req.sampleRate = sampleRate;
                    req.codec = codec;
                    req.deliveryMode = deliveryMode;
                    TtsResult res = voice.synthesize(req);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("speaker", spk);
                    item.put("result", res);
                    return item;
                }, pool))
                .toList();

        return futures.stream().map(CompletableFuture::join).toList();
    }

    public BetaEvalRun saveRun(BetaEvalRun run) {
        if (run.createdAt == null) run.createdAt = LocalDateTime.now();
        return repo.save(run);
    }

    public BetaEvalRun updateRating(Long id, Map<String, Object> body) {
        BetaEvalRun run = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Run not found: " + id));
        if (body.containsKey("ratingPronunciation")) run.ratingPronunciation = toInt(body.get("ratingPronunciation"));
        if (body.containsKey("ratingClarity")) run.ratingClarity = toInt(body.get("ratingClarity"));
        if (body.containsKey("ratingNaturalness")) run.ratingNaturalness = toInt(body.get("ratingNaturalness"));
        if (body.containsKey("ratingPace")) run.ratingPace = toInt(body.get("ratingPace"));
        if (body.containsKey("ratingTone")) run.ratingTone = toInt(body.get("ratingTone"));
        if (body.containsKey("ratingSuitability")) run.ratingSuitability = toInt(body.get("ratingSuitability"));
        if (body.containsKey("mispronouncedWords")) run.mispronouncedWords = str(body.get("mispronouncedWords"));
        if (body.containsKey("expectedBehavior")) run.expectedBehavior = str(body.get("expectedBehavior"));
        if (body.containsKey("actualBehavior")) run.actualBehavior = str(body.get("actualBehavior"));
        if (body.containsKey("severity")) run.severity = str(body.get("severity"));
        if (body.containsKey("reproducible")) {
            run.reproducible = body.get("reproducible") == null ? null : Boolean.valueOf(String.valueOf(body.get("reproducible")));
        }
        if (body.containsKey("suggestedFix")) run.suggestedFix = str(body.get("suggestedFix"));
        return repo.save(run);
    }

    public void deleteRun(Long id) { repo.deleteById(id); }

    public Map<String, Object> listWithSummary() {
        List<BetaEvalRun> runs = repo.findAllByOrderByIdDesc();
        long total = runs.size();
        long succeeded = runs.stream().filter(r -> r.ok).count();
        long totalChars = runs.stream().mapToLong(r -> r.charCount).sum();

        List<Long> latencies = runs.stream().filter(r -> r.latencyMs > 0).map(r -> r.latencyMs).sorted().toList();
        long avgLatency = latencies.isEmpty() ? 0 : Math.round(latencies.stream().mapToLong(Long::longValue).average().orElse(0));
        long p50 = latencies.isEmpty() ? 0 : latencies.get(latencies.size() / 2);
        long p95 = latencies.isEmpty() ? 0 : latencies.get(Math.min(latencies.size() - 1, (int) Math.floor(latencies.size() * 0.95)));

        Map<String, Object> humanRatings = new LinkedHashMap<>();
        humanRatings.put("label", "Subjective human evaluations (1-5) — recorded runs only");
        humanRatings.put("avgPronunciation", avgRating(runs, r -> r.ratingPronunciation));
        humanRatings.put("avgClarity", avgRating(runs, r -> r.ratingClarity));
        humanRatings.put("avgNaturalness", avgRating(runs, r -> r.ratingNaturalness));
        humanRatings.put("avgPace", avgRating(runs, r -> r.ratingPace));
        humanRatings.put("avgTone", avgRating(runs, r -> r.ratingTone));
        humanRatings.put("avgSuitability", avgRating(runs, r -> r.ratingSuitability));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRuns", total);
        summary.put("succeededRuns", succeeded);
        summary.put("failedRuns", total - succeeded);
        summary.put("successRatePct", total == 0 ? null : Math.round((succeeded * 1000.0) / total) / 10.0);
        summary.put("totalCharsSynthesized", totalChars);
        summary.put("avgLatencyMs", avgLatency);
        summary.put("p50LatencyMs", p50);
        summary.put("p95LatencyMs", p95);
        summary.put("issuesLogged", runs.stream().filter(r ->
                (r.mispronouncedWords != null && !r.mispronouncedWords.isBlank())
                || (r.actualBehavior != null && !r.actualBehavior.isBlank())).count());
        summary.put("humanRatings", humanRatings);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("summary", summary);
        out.put("runs", runs);
        return out;
    }

    public String exportCsv() {
        List<BetaEvalRun> runs = repo.findAllByOrderByIdDesc();
        StringBuilder sb = new StringBuilder();
        sb.append("id,created_at,test_case_id,category,model,speaker,language_code,delivery_mode,char_count,chunk_count,")
          .append("emotion_tags,sound_tags,pace,pitch,loudness,sample_rate,codec,ok,http_status,error_code,request_id,")
          .append("warnings,latency_ms,pronunciation_1_5,clarity_1_5,naturalness_1_5,pace_1_5,tone_1_5,suitability_1_5,")
          .append("mispronounced_words,expected_behavior,actual_behavior,severity,reproducible,suggested_fix,input_text\n");
        for (BetaEvalRun r : runs) {
            sb.append(csv(r.id)).append(',').append(csv(r.createdAt)).append(',').append(csv(r.testCaseId)).append(',')
              .append(csv(r.category)).append(',').append(csv(r.model)).append(',').append(csv(r.speaker)).append(',')
              .append(csv(r.languageCode)).append(',').append(csv(r.deliveryMode)).append(',').append(csv(r.charCount)).append(',')
              .append(csv(r.chunkCount)).append(',').append(csv(r.emotionTagsUsed)).append(',').append(csv(r.soundTagsUsed)).append(',')
              .append(csv(r.pace)).append(',').append(csv(r.pitch)).append(',').append(csv(r.loudness)).append(',')
              .append(csv(r.sampleRate)).append(',').append(csv(r.codec)).append(',').append(csv(r.ok)).append(',')
              .append(csv(r.httpStatus)).append(',').append(csv(r.errorCode)).append(',').append(csv(r.requestId)).append(',')
              .append(csv(r.warningsJson)).append(',').append(csv(r.latencyMs)).append(',').append(csv(r.ratingPronunciation)).append(',')
              .append(csv(r.ratingClarity)).append(',').append(csv(r.ratingNaturalness)).append(',').append(csv(r.ratingPace)).append(',')
              .append(csv(r.ratingTone)).append(',').append(csv(r.ratingSuitability)).append(',').append(csv(r.mispronouncedWords)).append(',')
              .append(csv(r.expectedBehavior)).append(',').append(csv(r.actualBehavior)).append(',').append(csv(r.severity)).append(',')
              .append(csv(r.reproducible)).append(',').append(csv(r.suggestedFix)).append(',').append(csv(r.inputText)).append('\n');
        }
        return sb.toString();
    }

    public String exportMarkdown() {
        Map<String, Object> data = listWithSummary();
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) data.get("summary");
        @SuppressWarnings("unchecked")
        List<BetaEvalRun> runs = (List<BetaEvalRun>) data.get("runs");

        StringBuilder md = new StringBuilder();
        md.append("# ASHA Saathi — Bulbul v4 Pro Beta Evaluation Report\n\n");
        md.append("> Track 8 (Beta Testers) · Synthetic test data only (no real patient PHI) · Human ratings are explicitly subjective evaluations.\n\n");
        md.append("## Recorded Session Metrics\n\n");
        md.append("- **Total runs recorded:** ").append(summary.get("totalRuns")).append('\n');
        md.append("- **Succeeded / Failed:** ").append(summary.get("succeededRuns")).append(" / ").append(summary.get("failedRuns")).append('\n');
        md.append("- **Success rate:** ").append(summary.get("successRatePct") == null ? "N/A" : summary.get("successRatePct") + "%").append('\n');
        md.append("- **Latency (Avg / P50 / P95):** ").append(summary.get("avgLatencyMs")).append(" ms / ")
          .append(summary.get("p50LatencyMs")).append(" ms / ").append(summary.get("p95LatencyMs")).append(" ms\n");
        md.append("- **Total characters synthesized:** ").append(summary.get("totalCharsSynthesized")).append('\n');
        md.append("- **Structured issues logged:** ").append(summary.get("issuesLogged")).append("\n\n");

        md.append("## Detailed Evaluation Matrix\n\n");
        if (runs.isEmpty()) {
            md.append("_No runs recorded yet. Execute tests in Bulbul Beta Lab and save evaluations to populate this report._\n");
            return md.toString();
        }
        md.append("| ID | Case | Speaker | Lang | Mode | Status | Latency | Request ID | Warnings | Human Ratings (P/C/N/Pa/T/S) | Issue / Fix |\n");
        md.append("|---|---|---|---|---|---|---:|---|---|---|---|\n");
        for (BetaEvalRun r : runs) {
            String ratings = String.join("/",
                    opt(r.ratingPronunciation), opt(r.ratingClarity), opt(r.ratingNaturalness),
                    opt(r.ratingPace), opt(r.ratingTone), opt(r.ratingSuitability));
            String issue = (r.mispronouncedWords == null || r.mispronouncedWords.isBlank() ? "" : "Words: " + r.mispronouncedWords + "; ")
                    + (r.actualBehavior == null || r.actualBehavior.isBlank() ? "" : "Observed: " + r.actualBehavior + "; ")
                    + (r.suggestedFix == null || r.suggestedFix.isBlank() ? "" : "Fix: " + r.suggestedFix);
            md.append("| #").append(r.id).append(" | ").append(cleanPipe(r.testCaseId))
              .append(" | `").append(cleanPipe(r.speaker)).append('`')
              .append(" | ").append(cleanPipe(r.languageCode)).append(" | ").append(cleanPipe(r.deliveryMode))
              .append(" | ").append(r.ok ? "OK" : "FAIL (" + opt(r.httpStatus) + ")")
              .append(" | ").append(r.latencyMs).append("ms")
              .append(" | `").append(cleanPipe(r.requestId)).append('`')
              .append(" | ").append(cleanPipe(r.warningsJson)).append(" | ").append(ratings)
              .append(" | ").append(cleanPipe(issue.trim())).append(" |\n");
        }
        return md.toString();
    }

    private Double avgRating(List<BetaEvalRun> runs, java.util.function.Function<BetaEvalRun, Integer> getter) {
        List<Integer> vals = runs.stream().map(getter).filter(Objects::nonNull).toList();
        if (vals.isEmpty()) return null;
        return Math.round(vals.stream().mapToInt(Integer::intValue).average().orElse(0) * 100.0) / 100.0;
    }
    private static Integer toInt(Object o) {
        if (o == null || String.valueOf(o).isBlank()) return null;
        try { return Integer.valueOf(String.valueOf(o)); } catch (Exception e) { return null; }
    }
    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static String opt(Object o) { return o == null ? "-" : String.valueOf(o); }
    private static String cleanPipe(String s) { return s == null || s.isBlank() ? "-" : s.replace("|", "/").replace("\n", " "); }
    private static String csv(Object val) { return val == null ? "" : "\"" + String.valueOf(val).replace("\"", "\"\"") + "\""; }
}
