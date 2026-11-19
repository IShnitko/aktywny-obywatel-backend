package pl.edu.pwr.io.gamification;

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
 * Księga rachunkowa punktów Aktywnego Obywatela (gamifikacja, rozdział pracy 4.x).
 * Jeden wiersz = jedno zdarzenie premiowane punktami: utworzenie zgłoszenia,
 * oddany głos, potwierdzony udział w akcji sąsiedzkiej, zorganizowanie
 * udanej inicjatywy lub wymiana punktów na nagrodę (kwota ujemna).
 * Unikalność (user_id, reason, ref_id) gwarantuje idempotencję przyznawania.
 */
@Entity
@Table(name = "points_ledger", uniqueConstraints = {
        @UniqueConstraint(name = "uq_points_user_reason_ref", columnNames = {"user_id", "reason", "ref_id"})
})
@Data
@NoArgsConstructor
public class PointsLedger {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;

    /** Kod powodu przyznania, patrz {@link PointsReason}. */
    private String reason;

    /** Liczba punktów: dodatnia (przyznanie) lub ujemna (wydanie na nagrodę). */
    private int amount;

    /** Identyfikator obiektu związanego (zgłoszenie / inicjatywa / redeem). */
    private Long refId;

    private LocalDateTime createdAt;

    public static PointsLedger of(Long userId, String reason, int amount, Long refId) {
        PointsLedger entry = new PointsLedger();
        entry.userId = userId;
        entry.reason = reason;
        entry.amount = amount;
        entry.refId = refId;
        entry.createdAt = LocalDateTime.now();
        return entry;
    }
}
