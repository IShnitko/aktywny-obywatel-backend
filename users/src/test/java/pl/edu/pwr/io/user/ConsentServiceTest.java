package pl.edu.pwr.io.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Wersjonowane zgody (Faza 4, RODO art. 7): rejestracja + idempotentność. */
@DisplayName("ConsentService – wersjonowane zgody dokumentów (Faza 4)")
class ConsentServiceTest {

    private UserConsentRepository consents;
    private ConsentService service;

    @BeforeEach
    void setUp() {
        consents = mock(UserConsentRepository.class);
        service = new ConsentService(consents);
        ReflectionTestUtils.setField(service, "termsVersion", "2026.11");
        ReflectionTestUtils.setField(service, "privacyVersion", "2026.11");
        ReflectionTestUtils.setField(service, "safetyVersion", "2026.11");
        when(consents.existsByUserIdAndConsentTypeAndDocumentVersion(any(), any(), any()))
                .thenReturn(false);
        when(consents.save(any(UserConsent.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Rejestracja zapisuje zgody: regulamin + polityka prywatności")
    void registrationRecordsBothConsents() {
        service.recordRegistrationConsents(1L);

        verify(consents).save(new UserConsent(1L, UserConsent.TERMS_OF_SERVICE, "2026.11"));
        verify(consents).save(new UserConsent(1L, UserConsent.PRIVACY_POLICY, "2026.11"));
    }

    @Test
    @DisplayName("Zgoda zapamiętuje wersję dokumentu z konfiguracji")
    void recordsConsentWithCurrentVersion() {
        UserConsent consent = service.record(1L, UserConsent.SAFETY_RULES);

        assertEquals(UserConsent.SAFETY_RULES, consent.getConsentType());
        assertEquals("2026.11", consent.getDocumentVersion());
    }

    @Test
    @DisplayName("Powtórna zgoda tej samej wersji jest idempotentna")
    void duplicateConsentIsIdempotent() {
        when(consents.existsByUserIdAndConsentTypeAndDocumentVersion(
                1L, UserConsent.TERMS_OF_SERVICE, "2026.11")).thenReturn(true);
        when(consents.findByUserIdOrderByAcceptedAtDesc(1L))
                .thenReturn(List.of(new UserConsent(1L, UserConsent.TERMS_OF_SERVICE, "2026.11")));

        UserConsent consent = service.record(1L, UserConsent.TERMS_OF_SERVICE);

        verify(consents, never()).save(any(UserConsent.class));
        assertEquals(UserConsent.TERMS_OF_SERVICE, consent.getConsentType());
    }

    @Test
    @DisplayName("Nieznany typ zgody → IllegalArgumentException")
    void unknownConsentTypeFails() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> service.currentVersion("MARKETING"));
    }
}
