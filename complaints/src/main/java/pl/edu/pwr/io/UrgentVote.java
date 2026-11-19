package pl.edu.pwr.io;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Potwierdzenie pilności zgłoszenia przez mieszkańca („Potwierdzam, że to pilne”).
 * Jeden głos na użytkownika i zgłoszenie; pierwsze potwierdzenie ustawia flagę
 * urgent na zgłoszeniu i podnosi je w listach.
 */
@Entity
@Table(name = "complaint_urgent_votes", uniqueConstraints = {
        @UniqueConstraint(name = "uq_urgent_vote", columnNames = {"complaint_id", "user_id"})
})
@Data
@NoArgsConstructor
public class UrgentVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long complaintId;
    private Long userId;

    private LocalDateTime createdAt;

    public static UrgentVote of(Long complaintId, Long userId) {
        UrgentVote vote = new UrgentVote();
        vote.complaintId = complaintId;
        vote.userId = userId;
        vote.createdAt = LocalDateTime.now();
        return vote;
    }
}
