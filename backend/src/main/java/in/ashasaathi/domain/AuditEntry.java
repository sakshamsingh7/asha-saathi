package in.ashasaathi.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "audit_entries")
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public LocalDateTime at = LocalDateTime.now();
    public String action;
    public Long visitId;
    @Column(length = 2000)
    public String detail;

    public AuditEntry() { }

    public AuditEntry(String action, Long visitId, String detail) {
        this.action = action;
        this.visitId = visitId;
        this.detail = detail;
    }
}
