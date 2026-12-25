package in.ashasaathi.dto;

import java.util.ArrayList;
import java.util.List;

/** Immutable per-request telemetry and audio payload for Bulbul v4 Pro (thread-safe). */
public class TtsResult {
    public boolean ok;
    public String provider;
    public String model;
    public String speaker;
    public String languageCode;
    public String deliveryMode;
    public String codec;
    public int sampleRate;
    public String audioMimeType;
    public String audioBase64;
    public List<String> audioChunksBase64 = new ArrayList<>();
    public List<String> chunkTexts = new ArrayList<>();
    public int chunkCount;
    public int charCount;
    public String requestId;
    public List<String> requestIds = new ArrayList<>();
    public List<String> warnings = new ArrayList<>();
    public List<String> localValidationWarnings = new ArrayList<>();
    public List<String> emotionTagsDetected = new ArrayList<>();
    public List<String> soundTagsDetected = new ArrayList<>();
    public long latencyMs;
    public Integer httpStatus;
    public String errorCode;
    public String error;
    public boolean aiVoiceDisclosureRequired = true;
    public String aiVoiceDisclosure = "AI-generated voice via Sarvam Bulbul v4 Pro (not a human recording).";
}
