package pl.edu.pwr.io.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Anonimizacja konta (Faza 4, RODO art. 17): PII usunięte, sesje odwołane,
 * prezentacja „Użytkownik usunięty” przez UserDirectory (deleted=true).
 */
@DisplayName("UserAnonymizationService – kasowanie konta (RODO art. 17)")
class UserAnonymizationServiceTest {

    private UserRepository users;
    private RefreshTokenService refreshTokens;
    private UserAnonymizationService service;

    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        refreshTokens = mock(RefreshTokenService.class);
        service = new UserAnonymizationService(users, refreshTokens);

        user = new User();
        user.setId(5L);
        user.setEmail("jan.kowalski@example.pl");
        user.setPhoneNumberHash("0123abcdef");
        user.setPasswordHash("bcrypt-hash");
        user.setFirstName("Jan");
        user.setLastName("Kowalski");
        user.setVerified(true);
        user.setModerator(true);
        user.setOidcSubject("sub-123");
        user.setOidcProvider("mobywatel");
        user.setUserProfile(new UserProfile());
        when(users.findById(5L)).thenReturn(Optional.of(user));
        when(refreshTokens.activeSessionsFor(5L)).thenReturn(2L);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Anonimizacja usuwa PII, odwołuje sesje i blokuje konto")
    void anonymizesAllPersonalData() {
        UserAnonymizationService.AnonymizationResult result = service.anonymize(5L);

        assertEquals(5L, result.userId());
        assertEquals(2, result.sessionsRevoked());

        assertEquals("anonymized+5@usuniety.invalid", user.getEmail());
        assertEquals("anonymized-5", user.getPhoneNumberHash());
        assertNull(user.getFirstName());
        assertNull(user.getLastName());
        assertNull(user.getOidcSubject());
        assertNull(user.getOidcProvider());
        assertNull(user.getUserProfile());
        assertFalse(user.isVerified());
        assertFalse(user.isModerator());
        assertTrue(user.isBlocked());
        assertTrue(user.isAnonymized());

        verify(refreshTokens).revokeAllForUser(5L);
        verify(users).save(user);
    }

    @Test
    @DisplayName("Anonimizacja jest idempotentna: ponowne wywołanie nie zmienia danych")
    void anonymizationIsIdempotent() {
        user.setAnonymized(true);

        service.anonymize(5L);

        assertEquals("jan.kowalski@example.pl", user.getEmail()); // dane nie ruszone ponownie
        verify(users, never()).save(any(User.class));
        verify(refreshTokens).revokeAllForUser(5L);
    }

    @Test
    @DisplayName("Nieistniejący użytkownik → IllegalArgumentException")
    void unknownUserFails() {
        when(users.findById(99L)).thenReturn(Optional.empty());
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> service.anonymize(99L));
    }
}
