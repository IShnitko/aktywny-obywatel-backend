package pl.edu.pwr.io.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Wpis niezmiennego dziennika audytu (Faza 4, RODO — rozdział 5 pracy).
 *
 * Tabela jest APPEND-ONLY: encja nigdy nie jest modyfikowana ani usuwana
 * (serwis {@link AuditService} wyłącznie zapisuje nowe wpisy, a repozytorium
 * nie udostępnia operacji UPDATE/DELETE). W produkcyjnej bazie PostgreSQL
 * migracja V27 dodatkowo zakłada trigger blokujący UPDATE/DELETE na poziomie
 * bazy — gwarancja niezaprzeczalności (non-repudiation).
 */
@Entity
@Table(name = "audit_log")
@Data
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Moment zdarzenia (wypełniany wyłącznie przy wstawieniu). */
    @Column(name = "timestamp", nullable = false, updatable = false)
    private LocalDateTime timestamp;

    /** Identyfikator aktora (null dla aktora systemowego lub urzędu). */
    @Column(name = "actor_id", updatable = false)
    private Long actorId;

    /** Rola aktora: ADMIN | MODERATOR | OFFICER | SYSTEM | USER. */
    @Column(name = "actor_role", nullable = false, updatable = false, length = 32)
    private String actorRole;

    /** Kod działania, patrz {@link AuditAction}. */
    @Column(nullable = false, updatable = false, length = 64)
    private String action;

    /** Typ obiektu docelowego (np. COMPLAINT, USER, DEPARTMENT). */
    @Column(name = "target_type", updatable = false, length = 64)
    private String targetType;

    /** Identyfikator obiektu docelowego (jako tekst — urzędy mają kody). */
    @Column(name = "target_id", updatable = false, length = 64)
    private String targetId;

    /** Metadane zdarzenia (JSON bez danych osobowych poza identyfikatorami). */
    @Column(name = "metadata_json", columnDefinition = "text", updatable = false)
    private String metadataJson;

    /** Hash SHA-256 (skrócony) adresu IP żądania — bez pełnego adresu (RODO). */
    @Column(name = "ip_hash", updatable = false, length = 64)
    private String ipHash;

    public static AuditLog of(AuditAction action, Long actorId, String actorRole,
                              String targetType, String targetId,
                              String metadataJson, String ipHash) {
        AuditLog entry = new AuditLog();
        entry.action = action.name();
        entry.actorId = actorId;
        entry.actorRole = actorRole == null ? "SYSTEM" : actorRole;
        entry.targetType = targetType;
        entry.targetId = targetId;
        entry.metadataJson = metadataJson;
        entry.ipHash = ipHash;
        return entry;
    }

    @PrePersist
    void onCreate() {
        this.timestamp = LocalDateTime.now();
    }
}
