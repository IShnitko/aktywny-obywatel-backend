package pl.edu.pwr.io.gamification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Serwis punktów Aktywnego Obywatela: przyznawanie (idempotentne względem
 * pary reason+refId), saldo, historia oraz automatyczna nagroda za nowe
 * zgłoszenie (nasłuch zdarzenia ComplaintCreatedEvent z modułu complaints).
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class PointsService {

    private final PointsLedgerRepository ledger;

    /** Powody, które użytkownik (właściciel konta) może wywołać sam z frontu. */
    private static final List<PointsReason> SELF_AWARDABLE =
            List.of(PointsReason.VOTE, PointsReason.JOIN_INITIATIVE, PointsReason.ORGANIZE_SUCCESS);

    /**
     * Przyznaje punkty za powód z domyślną wartością. Operacja jest idempotentna:
     * ponowne wywołanie z tymi samymi (userId, reason, refId) nie duplikuje wpisu.
     */
    public long award(Long userId, PointsReason reason, Long refId) {
        var existing = ledger.findFirstByUserIdAndReasonAndRefId(userId, reason.name(), refId);
        if (existing.isPresent()) {
            log.debug("Points already awarded: user {}, reason {}, ref {}", userId, reason, refId);
            return ledger.sumByUserId(userId);
        }
        ledger.save(PointsLedger.of(userId, reason.name(), reason.defaultAmount(), refId));
        long balance = ledger.sumByUserId(userId);
        log.info("Awarded {} pkt to user {} for {} (ref {}) — balance {}",
                reason.defaultAmount(), userId, reason, refId, balance);
        return balance;
    }

    /** Przyznanie z jawnym celem — dozwolone wyłącznie dla moderatora/admina. */
    public long awardTo(Long targetUserId, PointsReason reason, Long refId, boolean callerIsModeratorOrAdmin) {
        if (!callerIsModeratorOrAdmin) {
            throw new BusinessException("Przyznawanie punktów innym użytkownikom wymaga roli moderatora",
                    HttpStatus.FORBIDDEN);
        }
        return award(targetUserId, reason, refId);
    }

    /** Punkty za akcję front-endową: głos, udział, organizacja. Idempotentne. */
    public long awardForAction(Long currentUserId, String reasonCode, Long refId,
                               Long targetUserId, boolean callerIsModeratorOrAdmin) {
        PointsReason reason = PointsReason.parse(reasonCode)
                .orElseThrow(() -> new BusinessException("Nieznany powód przyznania punktów: " + reasonCode,
                        HttpStatus.BAD_REQUEST));
        if (reason == PointsReason.REDEEM) {
            throw new BusinessException("Wydatków w sklepie nie przyznaje się ręcznie", HttpStatus.BAD_REQUEST);
        }
        if (reason == PointsReason.CREATE_REPORT && !callerIsModeratorOrAdmin) {
            throw new BusinessException("Punkty za zgłoszenie przyznaje system automatycznie", HttpStatus.FORBIDDEN);
        }
        if (!SELF_AWARDABLE.contains(reason) && !callerIsModeratorOrAdmin) {
            throw new BusinessException("Ten powód przyznania wymaga roli moderatora", HttpStatus.FORBIDDEN);
        }
        if (targetUserId != null && !targetUserId.equals(currentUserId)) {
            return awardTo(targetUserId, reason, refId, callerIsModeratorOrAdmin);
        }
        return award(currentUserId, reason, refId);
    }

    @Transactional(readOnly = true)
    public long balance(Long userId) {
        return ledger.sumByUserId(userId);
    }

    /** Saldo + pozycja w rankingu mieszkańców. */
    @Transactional(readOnly = true)
    public GamificationDtos.PointsBalanceDto balanceWithRank(Long userId) {
        long balance = ledger.sumByUserId(userId);
        Map<Long, Long> sums = sumsPerUser();
        long higher = sums.entrySet().stream().filter(e -> e.getValue() > balance).count();
        return new GamificationDtos.PointsBalanceDto(balance, (int) higher + 1, sums.size());
    }

    @Transactional(readOnly = true)
    public Map<Long, Long> sumsPerUser() {
        Map<Long, Long> sums = new HashMap<>();
        for (Object[] row : ledger.sumPointsPerUser()) {
            sums.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return sums;
    }

    @Transactional(readOnly = true)
    public List<GamificationDtos.LedgerEntryDto> history(Long userId) {
        return ledger.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(e -> new GamificationDtos.LedgerEntryDto(e.getId(), e.getReason(), e.getAmount(),
                        e.getRefId(), e.getCreatedAt()))
                .toList();
    }

    /** Zapis zewnętrznej księgowania (np. wydatek w sklepie nagród). */
    public void saveLedgerEntry(PointsLedger entry) {
        ledger.save(entry);
    }

    /** Najlepsi użytkownicy wg sumy punktów — wiersze (userId, points). */
    @Transactional(readOnly = true)
    public List<Map.Entry<Long, Long>> topUsersByPoints(int limit) {
        return sumsPerUser().entrySet().stream()
                .sorted(Map.Entry.<Long, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .toList();
    }

    /** Automatyczne +20 pkt za utworzenie zgłoszenia (autor z eventu). */
    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        if (event.authorId() == null) {
            return;
        }
        award(event.authorId(), PointsReason.CREATE_REPORT, event.complaintId());
    }
}
