package in.ashasaathi.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Persistent beneficiary row in PostgreSQL.
 * Types: PREGNANT | POSTNATAL | NEWBORN | CHILD | ADULT.
 * Mother and newborn/child are ALWAYS separate rows linked via motherId.
 */
@Entity
@Table(name = "beneficiaries", indexes = {
        @Index(name = "idx_beneficiary_mother_id", columnList = "motherId"),
        @Index(name = "idx_beneficiary_type", columnList = "type"),
        @Index(name = "idx_beneficiary_village", columnList = "village")
})
public class Beneficiary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String name;

    /** PREGNANT | POSTNATAL | NEWBORN | CHILD | ADULT */
    @Column(nullable = false)
    public String type = "ADULT";

    /** F | M | OTHER */
    public String gender;
    public Integer age;
    public String village;
    public String mobile;
    public String rchId;

    /** Links a NEWBORN/CHILD row to the mother's Beneficiary ID (separate rows, never merged). */
    public Long motherId;

    public LocalDate lmp;
    public LocalDate edd;
    public LocalDate deliveryDate;
    /** HOME | FACILITY */
    public String deliveryPlace;
    public LocalDate birthDate;

    public boolean highRisk;
    @Column(length = 500)
    public String highRiskReason;
    @Column(length = 1000)
    public String householdNotes;

    public LocalDate createdOn = LocalDate.now();
    public LocalDateTime updatedAt = LocalDateTime.now();

    public Beneficiary() { }

    public Beneficiary(String name, String type, String village) {
        this.name = name;
        this.type = (type == null || type.isBlank()) ? "ADULT" : type;
        this.village = village;
    }
}
