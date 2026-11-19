package pl.edu.pwr.io.simulator;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Sprawa w zewnętrznym systemie instytucji (Symulator Systemów Zewnętrznych).
 * Powstaje w momencie doręczenia zgłoszenia kanałem REST PUSH (wywołanie
 * wychodzące z modułu routingu) lub gdy instytucja PULL pobierze zgłoszenie.
 * Unikalność (institution_code, idempotency_key) gwarantuje idempotencję
 * doręczeń (WF-87, WNF-50) — ponowna wysyłka nie tworzy drugiej sprawy.
 */
@Entity
@Table(
        name = "external_cases",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_external_case_idem", columnNames = {"institution_code", "idempotency_key"}),
                @UniqueConstraint(name = "uk_external_case_complaint", columnNames = {"institution_code", "complaint_id"})
        })
@Data
@NoArgsConstructor
public class ExternalCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institution_code", nullable = false, length = 32)
    private String institutionCode;

    @Column(name = "complaint_id", nullable = false)
    private Long complaintId;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String category;

    private String address;

    private boolean urgent;

    /** Pełny kanoniczny ładunek (CanonicalComplaintPayload) — podgląd w inspektorze. */
    @Column(columnDefinition = "TEXT")
    private String payload;

    /** Bieżący status w SŁOWNIKU ZEWNĘTRZNYM instytucji (np. PRZYJĘTE_DO_REALIZACJI). */
    @Column(name = "external_status", length = 80)
    private String externalStatus;

    /** Zmapowany status kanoniczny (NEW / ROUTED / IN_PROGRESS / RESOLVED). */
    @Column(name = "canonical_status", length = 30)
    private String canonicalStatus;

    @Column(name = "official_response", columnDefinition = "TEXT")
    private String officialResponse;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
