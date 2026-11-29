package pl.edu.pwr.io.controller.me;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.RefreshTokenService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserAnonymizationService;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.community.InitiativeService;
import pl.edu.pwr.io.UrgentVoteRepository;

import java.util.HashMap;
import java.util.Map;

/**
 * Kasowanie konta z kaskadową anonimizacją (Faza 4, RODO art. 17):
 *  1. usunięcie deklaracji udziału w nadchodzących inicjatywach (community);
 *  2. odwołanie wszystkich sesji (refresh tokeny — moduł users);
 *  3. anonimizacja konta: PII usunięte (e-mail, imię, nazwisko, hash telefonu,
 *     OIDC, profil), wiersz zachowany dla spójności dyskusji i punktów;
 *     prezentacja autora → „Użytkownik usunięty” (UserDirectory);
 *  4. usunięcie głosów pilności użytkownika;
 *  5. wpis w niezmiennym dzienniku audytu.
 *
 * Punkty i głosy konsultacji pozostają (pseudonimizowane identyfikatorem,
 * agregaty historyczne nie mogą być przekręcone po usunięciu konta).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountDeletionService {

    private final UserRepository users;
    private final UserAnonymizationService anonymization;
    private final RefreshTokenService refreshTokens;
    private final InitiativeService initiatives;
    private final UrgentVoteRepository urgentVotes;
    private final AuditService audit;

    public record DeletionResult(Long userId, int futureParticipationsRemoved,
                                 int sessionsRevoked, boolean alreadyAnonymized) {}

    /**
     * Pełny kaskadowy cykl usuwania konta. Idempotentny: ponowne wywołanie dla
     * już anonimizowanego konta jedynie odwołuje sesje.
     */
    @Transactional
    public DeletionResult deleteAccount(Long userId, boolean selfService, Long actorId, String ipHash) {
        User user = users.findById(userId)
                .orElseThrow(() -> BusinessException.notFound("Użytkownik nie istnieje"));
        if (user.isAdmin()) {
            throw new BusinessException("Nie można usunąć konta administratora",
                    org.springframework.http.HttpStatus.CONFLICT);
        }

        boolean already = user.isAnonymized();

        int participationsRemoved = initiatives.withdrawFutureParticipations(userId);
        refreshTokens.revokeAllForUser(userId);
        UserAnonymizationService.AnonymizationResult result = anonymization.anonymize(userId);
        urgentVotes.deleteByUserId(userId);

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("selfService", selfService);
        metadata.put("futureParticipationsRemoved", participationsRemoved);
        metadata.put("sessionsRevoked", result.sessionsRevoked());
        metadata.put("urgentVotesRemoved", true);
        metadata.put("alreadyAnonymized", already);
        audit.record(selfService ? AuditAction.USER_SELF_DELETED : AuditAction.USER_DELETED_BY_ADMIN,
                actorId, "ADMIN", "USER", userId, metadata, ipHash);

        log.info("Konto {} usunięte (selfService={}): {} przyszłych udziałów, {} sesji",
                userId, selfService, participationsRemoved, result.sessionsRevoked());
        return new DeletionResult(userId, participationsRemoved, result.sessionsRevoked(), already);
    }
}
