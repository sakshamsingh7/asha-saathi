package in.ashasaathi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.ashasaathi.dto.TtsRequest;
import in.ashasaathi.dto.TtsResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sarvam Bulbul v4 Pro expressive text-to-speech engine.
 * Thread-safe, timeout >= 90s, REST + HTTP streaming, 500-char auto-chunking with WAV stitching,
 * 12-tag validator, opus sample-rate guard, and 429/503/504 Retry-After backoff.
 */
@Service
public class SarvamVoiceService {

    public static final int PRO_MAX_CHARS = 500;

    public static final Set<String> EMOTION_TAGS = Set.of(
            "happy", "sad", "angry", "fear", "confused", "lust", "whisper", "shout"
    );
    public static final Set<String> SOUND_TAGS = Set.of(
            "LAUGH", "CRY", "SIGH", "COUGH"
    );
    public static final Set<String> SUPPORTED_LANGUAGES = Set.of(
            "hi-IN", "en-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "kn-IN", "ml-IN", "mr-IN", "pa-IN", "od-IN"
    );
    public static final Set<String> SUPPORTED_CODECS = Set.of(
            "wav", "mp3", "aac", "flac", "opus", "linear16", "mulaw", "alaw"
    );
    public static final Set<Integer> REST_SAMPLE_RATES = Set.of(8000, 16000, 22050, 24000, 32000, 44100, 48000);
    public static final Set<Integer> STREAM_SAMPLE_RATES = Set.of(8000, 16000, 22050, 24000);

    private static final Pattern ANGLE_TAG_PATTERN = Pattern.compile("<(/?)([A-Za-z0-9_:-]+)(?:\\s[^>]*)?>");
    private static final Pattern BRACKET_TAG_PATTERN = Pattern.compile("\\[(/?)([A-Za-z0-9_:-]+)\\]");
    private static final Pattern SENTENCE_SPLIT_PATTERN = Pattern.compile("(?<=[।.!?\\n])\\s+");

    private final String apiKey;
    private final String defaultModel;
    private final String defaultLanguage;
    private final String defaultSpeaker;
    private final int timeoutSeconds;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public SarvamVoiceService(
            @Value("${sarvam.api-key:}") String apiKey,
            @Value("${sarvam.tts-model:bulbul:v4-pro}") String model,
            @Value("${sarvam.tts-language:hi-IN}") String language,
            @Value("${sarvam.tts-speaker:roopa_hi_companion}") String speaker,
            @Value("${sarvam.tts-timeout-seconds:90}") int timeoutSeconds) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.defaultModel = (model == null || model.isBlank()) ? "bulbul:v4-pro" : model.trim();
        this.defaultLanguage = (language == null || language.isBlank()) ? "hi-IN" : language.trim();
        this.defaultSpeaker = (speaker == null || speaker.isBlank()) ? "roopa_hi_companion" : speaker.trim();
        this.timeoutSeconds = Math.max(65, timeoutSeconds);
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    public boolean enabled() { return !apiKey.isBlank(); }
    public String model() { return defaultModel; }
    public String language() { return defaultLanguage; }
    public String speaker() { return defaultSpeaker; }
    public int timeoutSeconds() { return timeoutSeconds; }

    public TtsResult synthesize(String text, String language) {
        TtsRequest req = new TtsRequest();
        req.text = text;
        req.languageCode = language;
        return synthesize(req);
    }

    public TtsResult synthesize(TtsRequest input) {
        long startNanos = System.nanoTime();
        TtsResult out = new TtsResult();
        String chosenModel = firstNonBlank(input == null ? null : input.model, defaultModel);
        String chosenSpeaker = firstNonBlank(input == null ? null : input.speaker, defaultSpeaker);
        String chosenLang = firstNonBlank(
                input == null ? null : input.languageCode,
                input == null ? null : input.language,
                defaultLanguage);
        if (!SUPPORTED_LANGUAGES.contains(chosenLang)) chosenLang = defaultLanguage;

        boolean useStream = input != null && "stream".equalsIgnoreCase(input.deliveryMode);
        String codec = firstNonBlank(input == null ? null : input.codec, useStream ? "mp3" : "wav").toLowerCase(Locale.ROOT);
        if (!SUPPORTED_CODECS.contains(codec)) codec = useStream ? "mp3" : "wav";

        int sampleRate = (input != null && input.sampleRate != null) ? input.sampleRate : 22050;
        if (useStream && !STREAM_SAMPLE_RATES.contains(sampleRate)) {
            out.localValidationWarnings.add("HTTP stream supports 8000/16000/22050/24000 Hz; adjusted to 22050 Hz.");
            sampleRate = 22050;
        } else if (!useStream && !REST_SAMPLE_RATES.contains(sampleRate)) {
            out.localValidationWarnings.add("Unsupported sample rate " + sampleRate + " Hz; adjusted to 22050 Hz.");
            sampleRate = 22050;
        }
        if ("opus".equals(codec) && sampleRate == 22050) {
            sampleRate = 24000;
            out.localValidationWarnings.add("Codec 'opus' requires a non-default sample rate; switched to 24000 Hz.");
        }

        out.model = chosenModel;
        out.speaker = chosenSpeaker;
        out.languageCode = chosenLang;
        out.deliveryMode = useStream ? "stream" : "rest";
        out.codec = codec;
        out.sampleRate = sampleRate;
        out.audioMimeType = mimeForCodec(codec);
        out.provider = "Sarvam Bulbul (" + chosenModel + ")";

        String text = (input == null || input.text == null) ? "" : input.text.trim();
        out.charCount = text.length();

        if (!enabled()) {
            out.ok = false;
            out.errorCode = "NOT_CONFIGURED";
            out.error = "SARVAM_API_KEY is not configured on the backend. Add it to .env and restart.";
            out.latencyMs = elapsedMs(startNanos);
            return out;
        }
        if (text.isEmpty()) {
            out.ok = false;
            out.errorCode = "EMPTY_TEXT";
            out.error = "Text cannot be empty.";
            out.latencyMs = elapsedMs(startNanos);
            return out;
        }

        TagInspection inspection = inspectTags(text);
        out.emotionTagsDetected.addAll(inspection.emotionTags);
        out.soundTagsDetected.addAll(inspection.soundTags);
        out.localValidationWarnings.addAll(inspection.warnings);

        if (inspection.speakableText.isBlank()) {
            out.ok = false;
            out.httpStatus = 400;
            out.errorCode = "TAGS_ONLY";
            out.error = "Text contains only tags and no spoken words. Bulbul v4 Pro returns 400 for tags-only text.";
            out.latencyMs = elapsedMs(startNanos);
            return out;
        }

        boolean autoChunk = input == null || input.autoChunk == null || input.autoChunk;
        List<String> chunks;
        if (text.length() <= PRO_MAX_CHARS) {
            chunks = List.of(text);
        } else if (!autoChunk) {
            out.ok = false;
            out.httpStatus = 400;
            out.errorCode = "TEXT_TOO_LONG";
            out.error = "Bulbul v4 Pro allows at most 500 characters per request (tags included). Enable auto-chunking or shorten text (" + text.length() + " chars).";
            out.latencyMs = elapsedMs(startNanos);
            return out;
        } else {
            chunks = splitForProLimit(text, PRO_MAX_CHARS);
            out.localValidationWarnings.add("Text exceeded 500 characters (" + text.length() + " chars); automatically split into " + chunks.size() + " ordered Pro requests preserving active emotion tags.");
        }

        out.chunkTexts.addAll(chunks);
        out.chunkCount = chunks.size();

        List<byte[]> rawAudioChunks = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            String chunkText = chunks.get(i);
            SingleCallResult call = useStream
                    ? callStreamWithRetry(chunkText, chosenLang, chosenModel, chosenSpeaker, codec, sampleRate, input)
                    : callRestWithRetry(chunkText, chosenLang, chosenModel, chosenSpeaker, codec, sampleRate, input);

            out.httpStatus = call.httpStatus;
            if (call.requestId != null && !call.requestId.isBlank()) {
                out.requestIds.add(call.requestId);
                if (out.requestId == null) out.requestId = call.requestId;
            }
            out.warnings.addAll(call.warnings);

            if (!call.ok) {
                out.ok = false;
                out.errorCode = call.errorCode;
                out.error = chunks.size() > 1
                        ? "Chunk " + (i + 1) + "/" + chunks.size() + " failed: " + call.error
                        : call.error;
                out.latencyMs = elapsedMs(startNanos);
                return out;
            }
            out.audioChunksBase64.add(call.audioBase64);
            rawAudioChunks.add(Base64.getDecoder().decode(call.audioBase64));
        }

        if (rawAudioChunks.size() == 1) {
            out.audioBase64 = out.audioChunksBase64.get(0);
        } else if ("wav".equals(codec)) {
            byte[] stitched = stitchWavClips(rawAudioChunks);
            out.audioBase64 = Base64.getEncoder().encodeToString(stitched);
        } else {
            out.audioBase64 = out.audioChunksBase64.get(0);
            out.localValidationWarnings.add("Multi-chunk playback uses ordered chunk queue for '" + codec + "'. Use 'wav' for a single stitched download.");
        }

        out.ok = true;
        out.latencyMs = elapsedMs(startNanos);
        return out;
    }

    public static TagInspection inspectTags(String text) {
        TagInspection info = new TagInspection();
        if (text == null) return info;

        Matcher am = ANGLE_TAG_PATTERN.matcher(text);
        while (am.find()) {
            boolean closing = "/".equals(am.group(1));
            String tag = am.group(2);
            String lower = tag.toLowerCase(Locale.ROOT);
            if (EMOTION_TAGS.contains(lower)) {
                if (!closing && !info.emotionTags.contains("<" + lower + ">")) {
                    info.emotionTags.add("<" + lower + ">");
                }
                if (!tag.equals(lower)) {
                    info.warnings.add("Tag '" + am.group(0) + "' should be lowercase: <" + (closing ? "/" : "") + lower + ">.");
                }
            } else {
                info.warnings.add("Unsupported tag/markup '" + am.group(0) + "' may be read aloud. Use only the 12 documented tags.");
            }
        }

        Matcher bm = BRACKET_TAG_PATTERN.matcher(text);
        while (bm.find()) {
            boolean closing = "/".equals(bm.group(1));
            String tag = bm.group(2);
            if (closing) {
                info.warnings.add("Sound tag '" + bm.group(0) + "' must never be closed — closed sound tags are read aloud.");
            } else if (SOUND_TAGS.contains(tag)) {
                if (!info.soundTags.contains("[" + tag + "]")) {
                    info.soundTags.add("[" + tag + "]");
                }
            } else {
                info.warnings.add("Unsupported sound tag '" + bm.group(0) + "' will be read aloud. Supported: [LAUGH], [CRY], [SIGH], [COUGH].");
            }
        }

        if (text.toLowerCase(Locale.ROOT).matches(".*\\((whispering|laughing|sighing|crying|shouting|happy|sad|angry)\\).*")) {
            info.warnings.add("Parenthetical stage directions like (whispering) are read aloud. Use <whisper> or [SIGH] instead.");
        }

        String stripped = ANGLE_TAG_PATTERN.matcher(text).replaceAll(" ");
        stripped = BRACKET_TAG_PATTERN.matcher(stripped).replaceAll(" ").trim();
        info.speakableText = stripped;
        return info;
    }

    public static List<String> splitForProLimit(String text, int maxChars) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) return result;
        String trimmed = text.trim();
        if (trimmed.length() <= maxChars) {
            result.add(trimmed);
            return result;
        }

        String[] sentences = SENTENCE_SPLIT_PATTERN.split(trimmed);
        String activeEmotion = null;
        StringBuilder current = new StringBuilder();

        for (String rawSentence : sentences) {
            String sentence = rawSentence.trim();
            if (sentence.isEmpty()) continue;

            String candidateSentence = sentence;
            if (current.length() == 0 && activeEmotion != null && !startsWithEmotionTag(sentence)) {
                candidateSentence = activeEmotion + sentence;
            }

            if (candidateSentence.length() > maxChars) {
                if (current.length() > 0) {
                    result.add(current.toString().trim());
                    current.setLength(0);
                }
                String prefix = (activeEmotion != null && !startsWithEmotionTag(sentence)) ? activeEmotion : "";
                String remaining = sentence;
                boolean firstPiece = true;
                while (remaining.length() > 0) {
                    String piecePrefix = firstPiece ? prefix : (activeEmotion != null ? activeEmotion : "");
                    int pieceBudget = Math.max(40, maxChars - piecePrefix.length());
                    if (remaining.length() <= pieceBudget) {
                        result.add((piecePrefix + remaining).trim());
                        remaining = "";
                    } else {
                        int cut = remaining.lastIndexOf(' ', pieceBudget);
                        if (cut < pieceBudget / 3) cut = pieceBudget;
                        String piece = remaining.substring(0, cut).trim();
                        result.add((piecePrefix + piece).trim());
                        remaining = remaining.substring(cut).trim();
                    }
                    firstPiece = false;
                }
                activeEmotion = updateActiveEmotion(activeEmotion, sentence);
                continue;
            }

            if (current.length() == 0) {
                current.append(candidateSentence);
            } else if (current.length() + 1 + sentence.length() <= maxChars) {
                current.append(' ').append(sentence);
            } else {
                result.add(current.toString().trim());
                current.setLength(0);
                String nextPrefix = (activeEmotion != null && !startsWithEmotionTag(sentence)) ? activeEmotion : "";
                current.append(nextPrefix).append(sentence);
            }
            activeEmotion = updateActiveEmotion(activeEmotion, sentence);
        }

        if (current.length() > 0) result.add(current.toString().trim());
        return result;
    }

    private static boolean startsWithEmotionTag(String s) {
        Matcher m = ANGLE_TAG_PATTERN.matcher(s);
        return m.find() && m.start() == 0 && !"/".equals(m.group(1))
                && EMOTION_TAGS.contains(m.group(2).toLowerCase(Locale.ROOT));
    }

    private static String updateActiveEmotion(String currentEmotion, String fragment) {
        String active = currentEmotion;
        Matcher m = ANGLE_TAG_PATTERN.matcher(fragment);
        while (m.find()) {
            boolean closing = "/".equals(m.group(1));
            String lower = m.group(2).toLowerCase(Locale.ROOT);
            if (!EMOTION_TAGS.contains(lower)) continue;
            if (closing) {
                if (("<" + lower + ">").equals(active)) active = null;
            } else {
                active = "<" + lower + ">";
            }
        }
        return active;
    }

    public static byte[] stitchWavClips(List<byte[]> wavClips) {
        if (wavClips == null || wavClips.isEmpty()) return new byte[0];
        if (wavClips.size() == 1) return wavClips.get(0);

        byte[] first = wavClips.get(0);
        int headerLen = findWavDataOffset(first);
        if (headerLen < 44) return first;

        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (byte[] clip : wavClips) {
            int offset = findWavDataOffset(clip);
            if (offset >= 44 && clip.length > offset) {
                pcm.write(clip, offset, clip.length - offset);
            }
        }

        byte[] pcmBytes = pcm.toByteArray();
        byte[] header = Arrays.copyOf(first, headerLen);
        int totalDataLen = pcmBytes.length;
        int riffSize = (headerLen - 8) + totalDataLen;

        ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(riffSize);
        ByteBuffer.wrap(header, headerLen - 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(totalDataLen);

        ByteArrayOutputStream combined = new ByteArrayOutputStream(headerLen + totalDataLen);
        combined.write(header, 0, headerLen);
        combined.write(pcmBytes, 0, totalDataLen);
        return combined.toByteArray();
    }

    private static int findWavDataOffset(byte[] wav) {
        if (wav == null || wav.length < 44) return -1;
        if (wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F') return -1;
        int pos = 12;
        while (pos + 8 <= wav.length) {
            boolean isData = wav[pos] == 'd' && wav[pos + 1] == 'a' && wav[pos + 2] == 't' && wav[pos + 3] == 'a';
            int chunkSize = ByteBuffer.wrap(wav, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            if (isData) return pos + 8;
            if (chunkSize < 0) return -1;
            pos += 8 + chunkSize + (chunkSize % 2);
        }
        return -1;
    }

    private Map<String, Object> buildPayload(String text, String lang, String model, String speaker,
                                             String codec, int sampleRate, TtsRequest input) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("text", text);
        payload.put("language_code", lang);
        payload.put("model", model);
        payload.put("speaker", speaker);
        payload.put("speech_sample_rate", sampleRate);
        payload.put("output_audio_codec", codec);

        if (input != null) {
            if (input.pace != null) payload.put("pace", clamp(input.pace, 0.5, 2.0));
            if (input.pitch != null) payload.put("pitch", clamp(input.pitch, -0.5, 0.5));
            if (input.loudness != null) payload.put("loudness", clamp(input.loudness, 0.1, 2.5));
            if (input.dictId != null && !input.dictId.isBlank()) payload.put("dict_id", input.dictId.trim());
        }
        return payload;
    }

    private SingleCallResult callRestWithRetry(String text, String lang, String model, String speaker,
                                               String codec, int sampleRate, TtsRequest input) {
        int maxAttempts = 3;
        SingleCallResult last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            last = callRestOnce(text, lang, model, speaker, codec, sampleRate, input);
            if (last.ok || !isRetryable(last.httpStatus) || attempt == maxAttempts) return last;
            sleepBackoff(last.retryAfterSeconds, attempt);
        }
        return last;
    }

    private SingleCallResult callRestOnce(String text, String lang, String model, String speaker,
                                          String codec, int sampleRate, TtsRequest input) {
        SingleCallResult res = new SingleCallResult();
        try {
            Map<String, Object> payload = buildPayload(text, lang, model, speaker, codec, sampleRate, input);
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.sarvam.ai/text-to-speech"))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> httpRes = http.send(req, HttpResponse.BodyHandlers.ofString());
            res.httpStatus = httpRes.statusCode();
            res.retryAfterSeconds = parseRetryAfter(httpRes.headers().firstValue("Retry-After").orElse(null));

            if (res.httpStatus < 200 || res.httpStatus >= 300) {
                populateHttpError(res, httpRes.body(), false);
                return res;
            }

            JsonNode root = mapper.readTree(httpRes.body());
            res.requestId = root.path("request_id").asText(null);
            extractWarnings(root.path("warnings"), res.warnings);

            JsonNode audios = root.path("audios");
            if (audios.isArray() && !audios.isEmpty() && !audios.get(0).asText().isBlank()) {
                res.ok = true;
                res.audioBase64 = audios.get(0).asText();
                return res;
            }
            res.errorCode = "EMPTY_AUDIO";
            res.error = "Sarvam response returned HTTP 200 but no audio payload.";
            return res;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            res.errorCode = "INTERRUPTED";
            res.error = "TTS request interrupted.";
            return res;
        } catch (java.net.http.HttpTimeoutException e) {
            res.httpStatus = 504;
            res.errorCode = "TIMEOUT";
            res.error = "Bulbul v4 Pro timed out after " + timeoutSeconds + "s. Try shorter text or retry.";
            return res;
        } catch (Exception e) {
            res.errorCode = "NETWORK_ERROR";
            res.error = e.getClass().getSimpleName() + ": " + truncate(e.getMessage());
            return res;
        }
    }

    private SingleCallResult callStreamWithRetry(String text, String lang, String model, String speaker,
                                                 String codec, int sampleRate, TtsRequest input) {
        int maxAttempts = 3;
        SingleCallResult last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            last = callStreamOnce(text, lang, model, speaker, codec, sampleRate, input);
            if (last.ok || !isRetryable(last.httpStatus) || attempt == maxAttempts) return last;
            sleepBackoff(last.retryAfterSeconds, attempt);
        }
        return last;
    }

    private SingleCallResult callStreamOnce(String text, String lang, String model, String speaker,
                                            String codec, int sampleRate, TtsRequest input) {
        SingleCallResult res = new SingleCallResult();
        try {
            Map<String, Object> payload = buildPayload(text, lang, model, speaker, codec, sampleRate, input);
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.sarvam.ai/text-to-speech/stream"))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<byte[]> httpRes = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            res.httpStatus = httpRes.statusCode();
            res.retryAfterSeconds = parseRetryAfter(httpRes.headers().firstValue("Retry-After").orElse(null));
            res.requestId = httpRes.headers().firstValue("x-request-id").orElse(null);

            httpRes.headers().firstValue("x-tts-warnings").ifPresent(raw -> {
                try {
                    extractWarnings(mapper.readTree(raw), res.warnings);
                } catch (Exception ignored) {
                    if (!raw.isBlank()) res.warnings.add(raw);
                }
            });

            if (res.httpStatus < 200 || res.httpStatus >= 300) {
                populateHttpError(res, new String(httpRes.body(), StandardCharsets.UTF_8), true);
                return res;
            }

            byte[] bytes = httpRes.body();
            if (bytes == null || bytes.length == 0) {
                res.errorCode = "EMPTY_STREAM";
                res.error = "Streaming endpoint returned empty audio bytes.";
                return res;
            }
            res.ok = true;
            res.audioBase64 = Base64.getEncoder().encodeToString(bytes);
            return res;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            res.errorCode = "INTERRUPTED";
            res.error = "Streaming TTS request interrupted.";
            return res;
        } catch (java.net.http.HttpTimeoutException e) {
            res.httpStatus = 504;
            res.errorCode = "TIMEOUT";
            res.error = "Bulbul v4 Pro stream timed out after " + timeoutSeconds + "s.";
            return res;
        } catch (Exception e) {
            res.errorCode = "NETWORK_ERROR";
            res.error = e.getClass().getSimpleName() + ": " + truncate(e.getMessage());
            return res;
        }
    }

    private void populateHttpError(SingleCallResult res, String body, boolean streamMode) {
        String snippet = truncate(body);
        if (res.httpStatus == 422) {
            res.errorCode = "PRO_NOT_ENABLED";
            res.error = "HTTP 422: Bulbul v4 Pro is not enabled for this account yet. Ask your Sarvam hackathon/Discord contact to enable bulbul:v4-pro (this is entitlement, not an invalid key). Details: " + snippet;
        } else if (res.httpStatus == 403) {
            res.errorCode = "INVALID_API_KEY";
            res.error = "HTTP 403: Missing or invalid SARVAM_API_KEY. Verify your key in .env. Details: " + snippet;
        } else if (res.httpStatus == 400) {
            res.errorCode = "BAD_REQUEST";
            res.error = streamMode
                    ? "HTTP 400: Invalid parameter, unsupported Pro voice, or HTTP streaming is not separately enabled for your account. Details: " + snippet
                    : "HTTP 400: Invalid voice/language/setting, >500 chars, or tags-only text. Details: " + snippet;
        } else if (res.httpStatus == 429 || res.httpStatus == 503 || res.httpStatus == 504) {
            res.errorCode = "TRANSIENT_OVERLOAD";
            res.error = "HTTP " + res.httpStatus + ": Sarvam service busy or slow after retries. Wait and retry or shorten text. Details: " + snippet;
        } else {
            res.errorCode = "HTTP_" + res.httpStatus;
            res.error = "Sarvam HTTP " + res.httpStatus + ": " + snippet;
        }
    }

    private void extractWarnings(JsonNode node, List<String> target) {
        if (node == null || node.isMissingNode() || node.isNull()) return;
        if (node.isArray()) {
            for (JsonNode w : node) target.add(w.isTextual() ? w.asText() : w.toString());
        } else {
            target.add(node.isTextual() ? node.asText() : node.toString());
        }
    }

    private boolean isRetryable(Integer status) {
        return status != null && (status == 429 || status == 503 || status == 504);
    }

    private int parseRetryAfter(String header) {
        if (header == null || header.isBlank()) return 0;
        try { return Math.min(10, Math.max(1, Integer.parseInt(header.trim()))); } catch (Exception ignored) { return 0; }
    }

    private void sleepBackoff(int retryAfterSeconds, int attempt) {
        long ms = retryAfterSeconds > 0 ? retryAfterSeconds * 1000L : (attempt * 1500L);
        try { Thread.sleep(Math.min(10000L, ms)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static double clamp(double v, double min, double max) { return Math.max(min, Math.min(max, v)); }
    private static long elapsedMs(long startNanos) { return Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L); }
    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return "";
    }
    private static String mimeForCodec(String codec) {
        return switch (codec) {
            case "mp3" -> "audio/mpeg";
            case "aac" -> "audio/aac";
            case "flac" -> "audio/flac";
            case "opus" -> "audio/ogg";
            default -> "audio/wav";
        };
    }
    private static String truncate(String value) {
        if (value == null || value.isBlank()) return "unknown error";
        return value.length() > 360 ? value.substring(0, 360) + "…" : value;
    }

    public Map<String, Object> catalog() {
        Map<String, Object> cat = new LinkedHashMap<>();
        cat.put("defaultModel", defaultModel);
        cat.put("defaultSpeaker", defaultSpeaker);
        cat.put("defaultLanguage", defaultLanguage);
        cat.put("maxCharsPerRequest", PRO_MAX_CHARS);
        cat.put("timeoutSeconds", timeoutSeconds);
        cat.put("aiVoiceDisclosure", "AI-generated voice via Sarvam Bulbul v4 Pro (not a human recording).");

        cat.put("languages", List.of(
                Map.of("code", "hi-IN", "label", "Hindi (हिन्दी)"),
                Map.of("code", "en-IN", "label", "English (India)"),
                Map.of("code", "mr-IN", "label", "Marathi (मराठी)"),
                Map.of("code", "bn-IN", "label", "Bengali (বাংলা)"),
                Map.of("code", "ta-IN", "label", "Tamil (தமிழ்)"),
                Map.of("code", "te-IN", "label", "Telugu (తెలుగు)"),
                Map.of("code", "gu-IN", "label", "Gujarati (ગુજરાતી)"),
                Map.of("code", "kn-IN", "label", "Kannada (ಕನ್ನಡ)"),
                Map.of("code", "ml-IN", "label", "Malayalam (മലയാളം)"),
                Map.of("code", "pa-IN", "label", "Punjabi (ਪੰਜਾਬੀ)"),
                Map.of("code", "od-IN", "label", "Odia (ଓଡ଼ିଆ)")
        ));

        cat.put("emotionTags", List.of(
                Map.of("tag", "<happy>", "closeTag", "</happy>", "use", "Joy, good news, warm greeting"),
                Map.of("tag", "<sad>", "closeTag", "</sad>", "use", "Empathy, goodbye, gentle sorrow"),
                Map.of("tag", "<angry>", "closeTag", "</angry>", "use", "Firm confrontation"),
                Map.of("tag", "<fear>", "closeTag", "</fear>", "use", "Suspense, urgency"),
                Map.of("tag", "<confused>", "closeTag", "</confused>", "use", "Doubt, puzzlement"),
                Map.of("tag", "<lust>", "closeTag", "</lust>", "use", "Adult romance"),
                Map.of("tag", "<whisper>", "closeTag", "</whisper>", "use", "Quiet secrets, night scenes"),
                Map.of("tag", "<shout>", "closeTag", "</shout>", "use", "Calling out, loud warnings")
        ));

        cat.put("soundTags", List.of(
                Map.of("tag", "[LAUGH]", "use", "Amusement, relief"),
                Map.of("tag", "[CRY]", "use", "Grief, being overwhelmed"),
                Map.of("tag", "[SIGH]", "use", "Tiredness, gentle exhale"),
                Map.of("tag", "[COUGH]", "use", "Illness, awkward pause")
        ));

        cat.put("voiceGroups", List.of(
                voiceGroup("ASHA Recommended (Hindi Companion & Care)", List.of(
                        voice("roopa_hi_companion", "Roopa (Hindi Companion)", "Warm, clear Hindi — ideal starter for ASHA read-back"),
                        voice("aparna_hi_customer", "Aparna (Hindi Customer)", "Polite, crisp Hindi clarity for visit confirmation"),
                        voice("aarti_hi_customer", "Aarti (Hindi Customer)", "Calm, reassuring care voice"),
                        voice("simran_hi_assistant", "Simran (Hindi Assistant)", "Structured app assistant delivery"),
                        voice("roopa_hi_narration", "Roopa (Hindi Narration)", "Steady narration for longer summaries"),
                        voice("shruti_hi_edtech", "Shruti (Hindi EdTech)", "Clear teaching pace for health guidance"),
                        voice("ratan_hi_customer_expressive", "Ratan (Hindi Expressive)", "Warm male expressive voice")
                )),
                voiceGroup("Friendly Companion & Soft/Whisper", List.of(
                        voice("aparna_en_companion", "Aparna (EN Companion)", "Expressive Indian English companion"),
                        voice("suman_hi_companion", "Suman (Hindi Companion)", "Friendly rural-warm Hindi companion"),
                        voice("shalini_hi_companion", "Shalini (Hindi Companion)", "Gentle conversational Hindi"),
                        voice("shubh_enhi_companion", "Shubh (Hinglish Companion)", "Code-mixed Hindi + English companion"),
                        voice("simran_en_therapist", "Simran (EN Therapist)", "Calm empathetic English"),
                        voice("simran_hi_latenight", "Simran (Hindi Whisper-Friendly)", "Soft, whisper-capable late-night voice"),
                        voice("ratan_hi_latenight_warm", "Ratan (Hindi Warm Whisper)", "Soft warm whisper-capable voice")
                )),
                voiceGroup("Reminders, EdTech & Documentary", List.of(
                        voice("roopa_hi_recovery", "Roopa (Hindi Reminder)", "Clear reminder pacing"),
                        voice("ratan_hi_recovery", "Ratan (Hindi Reminder)", "Firm calm reminder voice"),
                        voice("ishita_hi_edtech", "Ishita (Hindi EdTech)", "Articulate educational voice"),
                        voice("anand_hi_documentary", "Anand (Hindi Documentary)", "Authoritative documentary tone"),
                        voice("simran_hi_news", "Simran (Hindi News)", "Broadcast clarity for numbers & dates")
                )),
                voiceGroup("Regional Narration & Expressive Drama", List.of(
                        voice("mrunal_mr_narration", "Mrunal (Marathi Narration)", "Marathi storytelling & ASHA Maharashtra"),
                        voice("mukul_mr_stories", "Mukul (Marathi Stories)", "Expressive Marathi"),
                        voice("gokul_ta_narration", "Gokul (Tamil Narration)", "Tamil narration"),
                        voice("kavitha_te_narration", "Kavitha (Telugu Narration)", "Telugu narration"),
                        voice("suchitra_kn_narration", "Suchitra (Kannada Narration)", "Kannada narration"),
                        voice("harpreet_pa_narration", "Harpreet (Punjabi Narration)", "Punjabi narration"),
                        voice("mukul_hi_suspense", "Mukul (Hindi Suspense)", "High-drama tag stress testing"),
                        voice("chhavi_hi_kids", "Chhavi (Hindi Kids)", "Bright expressive kids storytelling")
                ))
        ));

        cat.put("testCases", List.of(
                testCase("HI-01", "Visit Confirmation", "hi-IN", "roopa_hi_companion",
                        "आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें। क्या यह जानकारी सही है?",
                        "Natural Hindi confirmation clarity and warm respectful cadence."),
                testCase("HI-02", "Clinical Acronyms (Code-Mix)", "hi-IN", "shubh_enhi_companion",
                        "पूजा वर्मा की आज की ANC विज़िट दर्ज हो गई है। नवजात शिशु की पहली HBNC विज़िट सोमवार को तय है।",
                        "Code-mixed Devanagari + ANC/HBNC acronym pronunciation."),
                testCase("HI-03", "Indian Names & Villages", "hi-IN", "aparna_hi_customer",
                        "वडगाँव की सुनीता पवार और कोलेवाड़ी की रेखा जाधव का फॉलो-अप रिकॉर्ड सुरक्षित किया गया है।",
                        "Devanagari personal names and rural village names."),
                testCase("HI-04", "Dates & Measurements", "hi-IN", "simran_hi_news",
                        "तारीख 25 दिसंबर। ब्लड प्रेशर 120 बटा 80, तापमान 98.4 डिग्री और वज़न 3.1 किलो दर्ज हुआ है।",
                        "Numeric measurements, decimal values, and unambiguous Hindi dates."),
                testCase("HI-05", "Calm Reminder (No Drama)", "hi-IN", "aarti_hi_customer",
                        "नमस्ते, याद दिलाना है कि कल सुबह आशा दीदी के साथ आयरन की गोली और जाँच के लिए मिलना है।",
                        "Calm, trustworthy reminder without theatrical alarm."),
                testCase("HI-06", "Missing-Field Prompt", "hi-IN", "simran_hi_assistant",
                        "<confused>माफ़ कीजिए, आज का तापमान और वज़न रिकॉर्ड में नहीं मिला।</confused> कृपया सेव करने से पहले जोड़ दें।",
                        "Gentle clarification prompt using <confused> closed early with </confused>."),
                testCase("HI-07", "Expressive Encouragement", "hi-IN", "roopa_hi_companion",
                        "<happy>बहुत बढ़िया! इस महीने आपकी सभी सात विज़िट समय पर पूरी हो गई हैं। [LAUGH]</happy> अब आप क्लेम शीट डाउनलोड कर सकती हैं।",
                        "Tests <happy>, [LAUGH] sound tag, and </happy> early close."),
                testCase("HI-08", "495-Char Pro Boundary", "hi-IN", "roopa_hi_narration",
                        "आज वडगाँव में तीन घर की मुलाक़ातें पूरी हुईं। पहली मुलाक़ात सुनीता पवार के घर हुई, जिनका सातवाँ महीना चल रहा है और ब्लड प्रेशर 120 बटा 80 दर्ज हुआ। दूसरी मुलाक़ात शोभा काले के नवजात शिशु की थी, जो छह दिन का है और वज़न 3.1 किलो है। तीसरी मुलाक़ात विठ्ठल कांबले की जाँच के लिए थी। सभी रिकॉर्ड आशा दीदी की पुष्टि के बाद सुरक्षित किए गए हैं। अगला फॉलो-अप 28 दिसंबर को तय किया गया है। कृपया जाने से पहले एक बार अपनी रजिस्टर सूची ज़रूर मिला लें। धन्यवाद।",
                        "Boundary test right under Bulbul v4 Pro's 500-character hard limit."),
                testCase("HI-09", ">500-Char Auto-Chunking", "hi-IN", "roopa_hi_narration",
                        "<happy>सुप्रभात आशा दीदी! आज का पूरा सारांश तैयार है।</happy> पहली विज़िट वडगाँव की सुनीता पवार की थी। उनका सातवाँ महीना है, ब्लड प्रेशर 120 बटा 80 और तापमान सामान्य है। दूसरी विज़िट कोलेवाड़ी की नेहा शर्मा के नवजात शिशु विवान की थी, जो तीन दिन का है और दूध ठीक से पी रहा है। माँ और बच्चे का रिकॉर्ड अलग-अलग सुरक्षित किया गया है। तीसरी विज़िट विठ्ठल कांबले के घर हुई। आपका मासिक हिसाब भी अपडेट हो गया है। कृपया सभी विवरण जाँच लें और किसी भी बदलाव के लिए बोलकर सुधार करें। आज के काम के लिए बहुत-बहुत धन्यवाद।",
                        "Exceeds 500 chars: validates sentence-boundary splitting and WAV stitching."),
                testCase("HI-10", "Marathi Field Read-Back", "mr-IN", "mrunal_mr_narration",
                        "आज सुनीता पवार यांच्या घरी भेट नोंदवली आहे. सातवा महिना सुरू आहे आणि रक्तदाब 120 बाय 80 आहे. कृपया माहिती तपासा.",
                        "Tests Marathi Devanagari pronunciation with mrunal_mr_narration.")
        ));
        return cat;
    }

    private Map<String, Object> voiceGroup(String group, List<Map<String, String>> voices) {
        return Map.of("group", group, "voices", voices);
    }
    private Map<String, String> voice(String id, String label, String note) {
        return Map.of("id", id, "label", label, "note", note);
    }
    private Map<String, String> testCase(String id, String title, String lang, String speaker, String text, String focus) {
        return Map.of("id", id, "title", title, "languageCode", lang, "speaker", speaker, "text", text, "focus", focus);
    }

    public static class TagInspection {
        public List<String> emotionTags = new ArrayList<>();
        public List<String> soundTags = new ArrayList<>();
        public List<String> warnings = new ArrayList<>();
        public String speakableText = "";
    }

    private static class SingleCallResult {
        boolean ok;
        Integer httpStatus;
        int retryAfterSeconds;
        String requestId;
        String audioBase64;
        String errorCode;
        String error;
        List<String> warnings = new ArrayList<>();
    }
}
