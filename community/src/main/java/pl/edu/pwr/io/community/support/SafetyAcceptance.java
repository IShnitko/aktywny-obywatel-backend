package pl.edu.pwr.io.community.support;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Akceptacja zasad bezpieczeństwa i dobrowolności udziału przed pierwszą
 * deklaracją udziału (WF-55). Zapisywana z datą i wersją zasad.
 */
@Entity
@Table(name = "community_safety_acceptance",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "rules_version"}))
@Data
@NoArgsConstructor
public class SafetyAcceptance {

    @jakarta.persistence.Id
    @jakarta.persistence.GeneratedValue(strategy = jakarta.persistence.GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private String rulesVersion;
    private LocalDateTime acceptedAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.acceptedAt = LocalDateTime.now();
    }

    public SafetyAcceptance(Long userId, String rulesVersion) {
        this.userId = userId;
        this.rulesVersion = rulesVersion;
    }
}
