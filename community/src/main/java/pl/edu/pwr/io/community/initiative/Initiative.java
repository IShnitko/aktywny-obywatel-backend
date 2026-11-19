package pl.edu.pwr.io.community.initiative;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Inicjatywa mieszkańców dla jednego zgłoszenia (tabela community_initiative).
 * „Jedna aktywna inicjatywa na zgłoszenie” (WF-53) egzekwowana w serwisie oraz
 * częściowym indeksem unikalnym w bazie (migration V19).
 */
@Entity
@Table(name = "community_initiative")
@Data
@NoArgsConstructor
public class Initiative {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long complaintId;
    private Long organizerId;

    private String title;
    @jakarta.persistence.Column(length = 2000)
    private String description;

    private LocalDateTime startsAt;
    /** Przewidywany czas trwania w minutach (WF-52). */
    private Integer durationMinutes;

    private Double lat;
    private Double lon;
    private String meetingPlace;

    private int minParticipants;
    private Integer maxParticipants;

    @Enumerated(EnumType.STRING)
    private InitiativeState state;

    /** Wysłano przypomnienie 24 h przed terminem (WF-70, idempotencja WNF-25). */
    private LocalDateTime reminderSentAt;

    /** Blokada optymistyczna (WNF-22). */
    @Version
    private Long version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @jakarta.persistence.PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public boolean organizerIs(Long userId) {
        return organizerId != null && organizerId.equals(userId);
    }
}
