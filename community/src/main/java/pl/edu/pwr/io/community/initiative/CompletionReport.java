package pl.edu.pwr.io.community.initiative;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Raport zakończenia wspólnej akcji (WF-66): opis prac, liczba faktycznych uczestników
 * oraz 1–5 zdjęć „po” przechowywanych w magazynie obiektów (klucze MinIO).
 */
@Entity
@Table(name = "community_completion_report")
@Data
@NoArgsConstructor
public class CompletionReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long initiativeId;
    private Long organizerId;

    @jakarta.persistence.Column(length = 2000)
    private String description;

    private int actualParticipants;

    /** Klucze obiektów MinIO; od 1 do 5 zdjęć (WNF-36: EXIF usuwa warstwa uploadu). */
    @jakarta.persistence.ElementCollection
    @jakarta.persistence.CollectionTable(name = "community_report_photo",
            joinColumns = @jakarta.persistence.JoinColumn(name = "report_id"))
    private List<String> photoKeys = new ArrayList<>();

    private LocalDateTime createdAt;

    @jakarta.persistence.PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
