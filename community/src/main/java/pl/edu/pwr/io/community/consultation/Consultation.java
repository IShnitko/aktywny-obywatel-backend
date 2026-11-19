package pl.edu.pwr.io.community.consultation;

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
 * Konsultacja mieszkańców nad jednym zgłoszeniem (tabela community_consultation).
 * Jedno zgłoszenie ma co najwyżej jedną konsultację (UNIQUE na complaint_id).
 */
@Entity
@Table(name = "community_consultation")
@Data
@NoArgsConstructor
public class Consultation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long complaintId;
    private String categoryCode;

    /** Autor zgłoszenia – potwierdza wynik wspólnej akcji (WF-67). */
    private Long complaintAuthorId;

    @Enumerated(EnumType.STRING)
    private ConsultationStatus status;

    @Enumerated(EnumType.STRING)
    private ConsultationResult result;

    /** Poziom samoorganizacji, jaki konsultacja obsługuje (z polityki kategorii). */
    @Enumerated(EnumType.STRING)
    private pl.edu.pwr.io.community.SelfOrganizationLevel policyLevel;

    private LocalDateTime startedAt;
    private LocalDateTime closesAt;
    private LocalDateTime closedAt;

    /** Blokada samoorganizacji po sprzeciwie instytucji (WF-40). */
    private boolean blockedByObjection;
    private String objectionReason;

    /** Blokada optymistyczna (WNF-22). */
    @Version
    private Long version;

    @jakarta.persistence.PrePersist
    void onCreate() {
        if (this.startedAt == null) {
            this.startedAt = LocalDateTime.now();
        }
    }

    public boolean isOpen() {
        return status == ConsultationStatus.OPEN;
    }

    public boolean isResolvedForComplaint() {
        return status == ConsultationStatus.CLOSED
                && (result == ConsultationResult.APPROVED || result == ConsultationResult.AWAITING_MODERATOR
                || result == ConsultationResult.REJECTED);
    }
}
