package in.ashasaathi.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "visits", indexes = {
        @Index(name = "idx_visit_beneficiary_id", columnList = "beneficiaryId"),
        @Index(name = "idx_visit_date", columnList = "visitDate")
})
public class Visit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public Long beneficiaryId;
    public String beneficiaryName;

    /** ANC | HBNC | HBYC | REGISTER | TB | FP | NCD | IMMUNIZATION | OTHER */
    public String kind;
    public LocalDate visitDate;
    public Integer scheduleDay;
    public Integer pregnancyMonth;

    public Integer bpSys;
    public Integer bpDia;
    public Double weightKg;
    public Double tempF;
    public Double hb;
    public Double sugar;

    @Column(length = 1000)
    public String symptoms;
    @Column(length = 1000)
    public String actions;
    @Column(length = 4000)
    public String flagsJson;
    @Column(length = 2000)
    public String rawText;

    public String language;
    public boolean referred;
    public String severity;
    public String incentiveCodes;

    public LocalDateTime createdAt = LocalDateTime.now();
    public boolean edited;

    /** Set once this visit's incentive lines have been exported & shared with ANM. */
    public Long claimExportId;
    public LocalDateTime claimExportedAt;
}
