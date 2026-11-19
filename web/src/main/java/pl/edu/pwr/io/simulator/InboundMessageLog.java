package pl.edu.pwr.io.simulator;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Dziennik komunikatów przychodzących (webhooków) od systemów zewnętrznych
 * instytucji (WF-88, S7). Każdy komunikat logowany jest z wynikiem mapowania
 * zewnętrznego słownika statusów na status kanoniczny — także odrzucone
 * (nieznany status, niedozwolony powrót) trafiają do dziennika i są widoczne
 * w monitorze integracji Strefy Urzędnika.
 */
@Entity
@Table(name = "inbound_message_log")
@Data
@NoArgsConstructor
public class InboundMessageLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institution_code", nullable = false, length = 32)
    private String institutionCode;

    @Column(name = "complaint_id")
    private Long complaintId;

    @Column(name = "external_status", length = 80)
    private String externalStatus;

    @Column(name = "mapped_status", length = 30)
    private String mappedStatus;

    @Column(nullable = false)
    private boolean accepted;

    /** OK | UNKNOWN_EXTERNAL_STATUS | INVALID_TRANSITION | NO_SUCH_CASE | ... */
    @Column(length = 60)
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String payload;

    /** WEBHOOK (wywołanie zwrotne systemu instytucji) | SIMULATOR (konsola urzędnika) */
    @Column(length = 20)
    private String source;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;
}
