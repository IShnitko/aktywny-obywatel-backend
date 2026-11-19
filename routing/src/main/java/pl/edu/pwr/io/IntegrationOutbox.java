package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Rejestr dostarczeń (outbox) — zapis każdej próby doręczenia zgłoszenia
 * do systemu instytucji (WF-89, scenariusz S7). Kanały: REST_PUSH (wywołanie
 * wychodzące), REST_PULL (zgłoszenie gotowe do pobrania przez urząd), EMAIL
 * (kanał awaryjny). Klucz idempotencji (WF-87) pozostaje niezmienny między
 * próbami — ponowna wysyłka nie tworzy duplikatu sprawy w systemie urzędu.
 */
@Entity
@Table(name = "integration_outbox")
@Data
@NoArgsConstructor
public class IntegrationOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long complaintId;

    @Column(name = "institution_code", length = 32)
    private String institutionCode;

    @Column(name = "institution_name")
    private String institutionName;

    /** REST_PUSH | REST_PULL | EMAIL */
    @Column(nullable = false, length = 20)
    private String channel;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    /** DELIVERED | FAILED | FALLBACK_EMAIL | PENDING */
    @Column(nullable = false, length = 30)
    private String status;

    @Column(nullable = false)
    private int attempts = 0;

    @Column(columnDefinition = "TEXT")
    private String lastError;

    /** Kanoniczny ładunek (CanonicalComplaintPayload) lub treść e-mail (JSON). */
    @Column(columnDefinition = "TEXT")
    private String payload;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
