package pl.edu.pwr.io.community.moderation;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Blokada dostępu do funkcji społecznościowych (WF-78): na czas lub bezterminowo
 * (until = null), z podaniem przyczyny.
 */
@Entity
@Table(name = "community_ban")
@Data
@NoArgsConstructor
public class CommunityBan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;

    /** Data wygaśnięcia blokady; null oznacza blokadę bezterminową. */
    private LocalDateTime until;

    private String reason;
    private LocalDateTime createdAt;
    private Long createdBy;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public boolean isCurrentlyActive() {
        return until == null || until.isAfter(LocalDateTime.now());
    }
}
