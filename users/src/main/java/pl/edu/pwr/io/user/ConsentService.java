package pl.edu.pwr.io.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Wersjonowane zgody dokumentów prawnych (Faza 4, RODO art. 7): regulamin,
 * polityka prywatności, zasady bezpieczeństwa. Wersje dokumentów pochodzą
 * z konfiguracji (legal.*), rejestracja zapisuje zgody początkowe.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConsentService {

    private final UserConsentRepository consents;

    @Value("${legal.terms-version:2026.11}")
    private String termsVersion;

    @Value("${legal.privacy-version:2026.11}")
    private String privacyVersion;

    @Value("${legal.safety-version:2026.11}")
    private String safetyVersion;

    public String currentVersion(String consentType) {
        return switch (consentType) {
            case UserConsent.TERMS_OF_SERVICE -> termsVersion;
            case UserConsent.PRIVACY_POLICY -> privacyVersion;
            case UserConsent.SAFETY_RULES -> safetyVersion;
            default -> throw new IllegalArgumentException("Nieznany typ zgody: " + consentType);
        };
    }

    /** Zgody początkowe przy rejestracji konta (regulamin + polityka prywatności). */
    @Transactional
    public void recordRegistrationConsents(Long userId) {
        record(userId, UserConsent.TERMS_OF_SERVICE);
        record(userId, UserConsent.PRIVACY_POLICY);
    }

    /** Zapis zgody na konkretny typ dokumentu w jego bieżącej wersji (idempotentny). */
    @Transactional
    public UserConsent record(Long userId, String consentType) {
        String version = currentVersion(consentType);
        if (consents.existsByUserIdAndConsentTypeAndDocumentVersion(userId, consentType, version)) {
            return consents.findByUserIdOrderByAcceptedAtDesc(userId).stream()
                    .filter(c -> c.getConsentType().equals(consentType) && c.getDocumentVersion().equals(version))
                    .findFirst()
                    .orElseThrow();
        }
        UserConsent saved = consents.save(new UserConsent(userId, consentType, version));
        log.info("Zapisano zgodę {} (wersja {}) dla użytkownika {}", consentType, version, userId);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<UserConsent> consentsFor(Long userId) {
        return consents.findByUserIdOrderByAcceptedAtDesc(userId);
    }
}
