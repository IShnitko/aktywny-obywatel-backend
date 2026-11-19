package pl.edu.pwr.io.community.message;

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
 * Wiadomość w publicznej dyskusji zgłoszenia (tabela community_message).
 * Indeks (complaint_id, created_at) wspiera stronicowanie kursorowe (WF-45, WNF-20).
 * Treść przechowywana jako zwykły tekst – frontend nie interpretuje HTML (WNF-28).
 */
@Entity
@Table(name = "community_message")
// Indeks (complaint_id, created_at) tworzy wyłącznie migracja Flyway V19 (WNF-43)
@Data
@NoArgsConstructor
public class DiscussionMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long complaintId;

    /** Autor wiadomości; null dla wiadomości systemowych (WF-50). */
    private Long authorId;

    @Enumerated(EnumType.STRING)
    private MessageType type;

    private String content;

    /** Odpowiedź na wskazaną wiadomość – cytowanie (WF-48). */
    private Long replyToId;

    /** Wiadomość zgłoszona i automatycznie ukryta do decyzji moderatora (WF-76). */
    private boolean hidden;
    private boolean edited;
    private boolean deleted;
    private boolean pinned;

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

    /** Usunięcie logiczne (WF-47). */
    public void softDelete() {
        this.deleted = true;
        this.content = null;
        this.replyToId = null;
    }

    public boolean isVisible() {
        return !hidden && !deleted;
    }
}
