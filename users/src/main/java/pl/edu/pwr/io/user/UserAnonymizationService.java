package pl.edu.pwr.io.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Anonimizacja konta (Faza 4, RODO art. 17): wiersz użytkownika pozostaje
 * w bazie dla spójności kluczy obcych dyskusji i księgi punktów, ale traci
 * wszystkie dane osobowe (e-mail, imię, nazwisko, hash telefonu, powiązania
 * OIDC, profil szyfrowany). Sesje (refresh tokeny) są odwoływane, konto
 * trwale blokowane — ponowne logowanie niemożliwe.
 *
 * Treści publiczne (wiadomości) zachowują authorId — prezentacja autora
 * rozwiązuje się do „Użytkownik usunięty” (UserDirectory.displayName).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserAnonymizationService {

    private final UserRepository users;
    private final RefreshTokenService refreshTokens;

    /** Wynik anonimizacji: liczba odwołanych sesji. */
    public record AnonymizationResult(Long userId, int sessionsRevoked) {}

    @Transactional
    public AnonymizationResult anonymize(Long userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Użytkownik nie istnieje: " + userId));

        if (user.isAnonymized()) {
            // Idempotencja: konto już anonimizowane – jedynie odświeżamy odwołanie sesji.
            refreshTokens.revokeAllForUser(userId);
            return new AnonymizationResult(userId, 0);
        }

        int sessions = countActiveSessions(userId);
        refreshTokens.revokeAllForUser(userId);

        // Odlinkowanie profilu (orphanRemoval usuwa zaszyfrowane dane profilu).
        user.setUserProfile(null);
        // PII → neutralne placeholder-y; wartości muszą pozostać unikalne (constrainty).
        user.setEmail("anonymized+" + userId + "@usuniety.invalid");
        user.setPhoneNumberHash("anonymized-" + userId);
        user.setPasswordHash(UUID.randomUUID().toString());
        user.setFirstName(null);
        user.setLastName(null);
        user.setVerified(false);
        user.setModerator(false);
        user.setBlocked(true);
        user.setOidcSubject(null);
        user.setOidcProvider(null);
        user.setAnonymized(true);
        users.save(user);

        log.info("Konto {} zanonimizowane (RODO art. 17): PII usunięte, {} sesji odwołanych",
                userId, sessions);
        return new AnonymizationResult(userId, sessions);
    }

    private int countActiveSessions(Long userId) {
        return (int) refreshTokens.activeSessionsFor(userId);
    }
}
