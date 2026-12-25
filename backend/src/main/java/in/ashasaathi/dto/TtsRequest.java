package in.ashasaathi.dto;

/** Bulbul v4 Pro synthesis request parameters. */
public class TtsRequest {
    public String text;
    public String language;
    public String languageCode;
    public String speaker;
    public String model;
    /** "rest" (default) or "stream" (HTTP streaming endpoint; separately enabled on account). */
    public String deliveryMode = "rest";
    public Double pace;
    public Double pitch;
    public Double loudness;
    public Integer sampleRate;
    public String codec;
    public String dictId;
    /** When true (default), splits text >500 chars at sentence boundaries and preserves emotion tags. */
    public Boolean autoChunk = true;
}
