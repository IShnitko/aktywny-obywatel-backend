package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Kanoniczny rejestr dostarczeń (Faza 5): jedna pozycja na parę
 * (zgłoszenie, instytucja) z niezmiennym kluczem idempotencji (WF-87, WNF-50).
 * W odróżnieniu od integration_outbox (podgląd S7) zawiera pełną rozliczalność
 * odpornego pipeline'u: łączną liczbę prób, ostatni błąd, referencję zewnętrzną
 * (np. service_request_id Open311) oraz status zewnętrzny po mapowaniu.
 *
 * Statusy: PENDING → DELIVERED | FAILED | FALLBACK_EMAIL.
 */
@Entity
@Table(
        name = "delivery",
        uniqueConstraints = @UniqueConstraint(name = "uk_delivery_idem", columnNames = {"institution_code", "idempotency_key"}))
@Data
@NoArgsConstructor
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "complaint_id", nullable = false)
    private Long complaintId;

    @Column(name = "institution_code", nullable = false, length = 32)
    private String institutionCode;

    @Column(name = "institution_name")
    private String institutionName;

    /** REST_PUSH | REST_PULL | EMAIL | OPEN311 — kanał doręczenia. */
    @Column(nullable = false, length = 20)
    private String channel;

    /** REST_PUSH | OPEN311 | TEMPLATE | EMAIL — adapter wykonujący doręczenie. */
    @Column(length = 30)
    private String adapter;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    /** PENDING | DELIVERED | FAILED | FALLBACK_EMAIL */
    @Column(nullable = false, length = 30)
    private String status = "PENDING";

    /** Łączna liczba prób REST (bez próby kanału awaryjnego e-mail). */
    @Column(nullable = false)
    private int attempts = 0;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    /** Referencja w zewnętrznym systemie (Open311: service_request_id). */
    @Column(name = "external_ref", length = 255)
    private String externalRef;

    /** Ostatni status w słowniku zewnętrznym instytucji (polling Open311). */
    @Column(name = "external_status", length = 80)
    private String externalStatus;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
