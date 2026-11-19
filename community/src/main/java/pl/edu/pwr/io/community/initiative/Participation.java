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
import pl.edu.pwr.io.community.ParticipationAnswer;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Deklaracja udziału mieszkańca w inicjatywie (tabela community_participation).
 * Unikalność (initiative_id, user_id) zapewnia idempotentność ankiety (WNF-21).
 * Osoby ponad limit trafiają na listę rezerwową (WF-59).
 */
@Entity
@Table(name = "community_participation",
        uniqueConstraints = @UniqueConstraint(columnNames = {"initiative_id", "user_id"}))
@Data
@NoArgsConstructor
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long initiativeId;
    private Long userId;

    @Enumerated(EnumType.STRING)
    private ParticipationAnswer answer;

    /** Po zmianie terminu/miejsca deklaracja wymaga ponownego potwierdzenia (WF-60). */
    private boolean needsReconfirm;

    /** Osoba jest na liście rezerwowej (limit miejsc osiągnięty, WF-59). */
    private boolean waitlisted;

    private LocalDateTime declaredAt;
    private LocalDateTime updatedAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.declaredAt = LocalDateTime.now();
        this.updatedAt = this.declaredAt;
    }

    @jakarta.persistence.PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Participation(Long initiativeId, Long userId, ParticipationAnswer answer) {
        this.initiativeId = initiativeId;
        this.userId = userId;
        this.answer = answer;
    }
}
