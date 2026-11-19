package pl.edu.pwr.io.community.initiative;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Potwierdzenie lub zakwestionowanie wyniku akcji (WF-67, WF-69).
 * Potwierdza autor zgłoszenia albo co najmniej dwóch uczestników innych niż organizator.
 */
@Entity
@Table(name = "community_verification",
        uniqueConstraints = @UniqueConstraint(columnNames = {"report_id", "user_id"}))
@Data
@NoArgsConstructor
public class Verification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long reportId;
    private Long userId;

    @Enumerated(EnumType.STRING)
    private VerificationDecision decision;

    private LocalDateTime createdAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Verification(Long reportId, Long userId, VerificationDecision decision) {
        this.reportId = reportId;
        this.userId = userId;
        this.decision = decision;
    }

    public enum VerificationDecision {
        CONFIRMS,
        DISPUTES
    }
}
