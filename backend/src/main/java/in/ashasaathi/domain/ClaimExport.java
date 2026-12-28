package in.ashasaathi.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "claim_exports", indexes = {
        @Index(name = "idx_claim_export_month", columnList = "monthKey")
})
public class ClaimExport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public String monthKey;
    public String batchCode;
    public int visitCount;
    public int verifiedTotalInr;
    public int indicativeTotalInr;
    public int estimatedTotalInr;

    @Column(length = 2000)
    public String summary;

    @Column(length = 16000)
    public String csvContent;

    public LocalDateTime exportedAt = LocalDateTime.now();
}
