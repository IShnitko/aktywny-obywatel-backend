package pl.edu.pwr.io.community.moderation;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Zgłoszenie treści lub inicjatywy jako naruszającej zasady (WF-75).
 * Po zgłoszeniu przez co najmniej 3 różnych użytkowników treść jest ukrywana (WF-76).
 */
@Entity
@Table(name = "community_content_report")
@Data
@NoArgsConstructor
public class ContentReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long reporterId;

    /** Typ zgłoszonej treści: MESSAGE albo INITIATIVE (WF-75). */
    @Enumerated(EnumType.STRING)
    private pl.edu.pwr.io.community.ReportTarget target;

    private Long messageId;
    private Long initiativeId;

    private String reason;

    @Enumerated(EnumType.STRING)
    private ReportStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime decidedAt;
    private Long decidedBy;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.status = ReportStatus.PENDING;
    }

    public enum ReportStatus {
        PENDING,
        RESOLVED
    }
}
