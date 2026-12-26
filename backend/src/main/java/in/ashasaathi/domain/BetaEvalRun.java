package in.ashasaathi.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "beta_eval_runs")
public class BetaEvalRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public String testCaseId;
    public String category;
    public String model;
    public String speaker;
    public String languageCode;
    public String deliveryMode;

    @Column(length = 2500)
    public String inputText;

    public int charCount;
    public int chunkCount;
    public String emotionTagsUsed;
    public String soundTagsUsed;

    public Double pace;
    public Double pitch;
    public Double loudness;
    public Integer sampleRate;
    public String codec;
    public String dictId;

    public boolean ok;
    public Integer httpStatus;
    public String errorCode;
    @Column(length = 1000)
    public String errorMessage;
    public String requestId;
    @Column(length = 2000)
    public String warningsJson;
    public long latencyMs;

    public Integer ratingPronunciation;
    public Integer ratingClarity;
    public Integer ratingNaturalness;
    public Integer ratingPace;
    public Integer ratingTone;
    public Integer ratingSuitability;

    @Column(length = 500)
    public String mispronouncedWords;
    @Column(length = 1000)
    public String expectedBehavior;
    @Column(length = 1000)
    public String actualBehavior;
    public String severity;
    public Boolean reproducible;
    @Column(length = 1000)
    public String suggestedFix;

    public LocalDateTime createdAt = LocalDateTime.now();
}
