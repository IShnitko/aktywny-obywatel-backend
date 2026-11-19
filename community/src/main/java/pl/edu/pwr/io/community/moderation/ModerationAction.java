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
 * Dziennik działań moderacyjnych: kto, kiedy, co i dlaczego (WF-79).
 */
@Entity
@Table(name = "community_moderation_action")
@Data
@NoArgsConstructor
public class ModerationAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long moderatorId;

    @Enumerated(EnumType.STRING)
    private ActionType action;

    /** Opis obiektu działania, np. „message:42”, „initiative:7”, „user:15”. */
    private String targetType;
    private Long targetId;

    private String reason;
    private LocalDateTime performedAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.performedAt = LocalDateTime.now();
    }

    public enum ActionType {
        HIDE_MESSAGE,
        RESTORE_MESSAGE,
        DELETE_MESSAGE,
        ACCEPT_QUALIFICATION,
        OVERRIDE_QUALIFICATION,
        REJECT_INITIATIVE,
        CANCEL_INITIATIVE,
        ACCEPT_REPORT,
        REJECT_REPORT,
        BAN_USER,
        UNBAN_USER
    }
}
