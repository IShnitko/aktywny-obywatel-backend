package pl.edu.pwr.io.community.consultation;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import pl.edu.pwr.io.community.VoteOption;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Jeden głos mieszkańca w konsultacji. Unikalność (consultation_id, user_id)
 * gwarantuje idempotentność głosowania (WNF-21) – ponowne głosowanie zmienia głos.
 */
@Entity
@Table(name = "community_consultation_vote",
        uniqueConstraints = @UniqueConstraint(columnNames = {"consultation_id", "user_id"}))
@Data
@NoArgsConstructor
public class ConsultationVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long consultationId;
    private Long userId;

    @jakarta.persistence.Column(name = "vote_option")
    @Enumerated(EnumType.STRING)
    private VoteOption option;

    private LocalDateTime votedAt;
    private LocalDateTime updatedAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.votedAt = LocalDateTime.now();
        this.updatedAt = this.votedAt;
    }

    @jakarta.persistence.PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public ConsultationVote(Long consultationId, Long userId, VoteOption option) {
        this.consultationId = consultationId;
        this.userId = userId;
        this.option = option;
    }
}
