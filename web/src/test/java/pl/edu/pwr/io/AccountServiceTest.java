package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.PasswordResetRequestedEvent;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountServiceTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordResetTokenRepository tokenRepository = mock(PasswordResetTokenRepository.class);
    private final NotificationPreferencesRepository prefsRepository = mock(NotificationPreferencesRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private AccountService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new AccountService(userRepository, tokenRepository, prefsRepository, encoder, publisher,
                new PhoneHasher("test-phone-hash-key-0123456789abcdef"));
        user = new User();
        user.setId(1L);
        user.setEmail("jan@example.com");
        user.setPasswordHash(encoder.encode("Stare1234"));
        user.setVerified(true);
        when(userRepository.findByEmail("jan@example.com")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void requestPasswordResetPublishesEventAndStoresOnlyHash() {
        service.requestPasswordReset("Jan@Example.com");

        ArgumentCaptor<PasswordResetRequestedEvent> event = ArgumentCaptor.forClass(PasswordResetRequestedEvent.class);
        verify(publisher).publishEvent(event.capture());
        ArgumentCaptor<PasswordResetToken> token = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(token.capture());

        assertEquals("jan@example.com", event.getValue().email());
        assertNotEquals(event.getValue().token(), token.getValue().getTokenHash());
        assertTrue(token.getValue().getExpiresAt().isAfter(Instant.now()));
    }

    @Test
    void requestPasswordResetForUnknownEmailIsSilent() {
        service.requestPasswordReset("nobody@example.com");
        verifyNoInteractions(publisher);
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void confirmPasswordResetChangesPasswordAndConsumesToken() {
        service.requestPasswordReset("jan@example.com");
        ArgumentCaptor<PasswordResetRequestedEvent> event = ArgumentCaptor.forClass(PasswordResetRequestedEvent.class);
        verify(publisher).publishEvent(event.capture());
        ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(saved.capture());
        when(tokenRepository.findByTokenHash(saved.getValue().getTokenHash())).thenReturn(Optional.of(saved.getValue()));

        service.confirmPasswordReset(event.getValue().token(), "Nowe12345");

        assertTrue(encoder.matches("Nowe12345", user.getPasswordHash()));
        verify(tokenRepository).delete(saved.getValue());
    }

    @Test
    void confirmPasswordResetRejectsUnknownAndWeak() {
        when(tokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.confirmPasswordReset("bad", "Nowe12345"));
        assertThrows(BusinessException.class, () -> service.confirmPasswordReset("bad", "short"));
    }

    @Test
    void changePasswordRequiresCurrentPassword() {
        assertThrows(BusinessException.class, () -> service.changePassword("jan@example.com", "zle", "Nowe12345"));
        service.changePassword("jan@example.com", "Stare1234", "Nowe12345");
        assertTrue(encoder.matches("Nowe12345", user.getPasswordHash()));
    }

    @Test
    void updateProfileChangesNamesButRejectsEmailChange() {
        UserProfileDto dto = service.updateProfile("jan@example.com",
                new UpdateProfileRequestDto("jan@example.com", "Janusz", "Nowak", null));
        assertEquals("Janusz", dto.firstName());
        assertEquals("Nowak", dto.lastName());

        assertThrows(BusinessException.class, () -> service.updateProfile("jan@example.com",
                new UpdateProfileRequestDto("inny@example.com", "Janusz", "Nowak", null)));
    }

    @Test
    void notificationPreferencesDefaultsAndUpdate() {
        when(prefsRepository.findById(1L)).thenReturn(Optional.empty());
        when(prefsRepository.save(any(NotificationPreferences.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationPreferencesDto defaults = service.getNotificationPreferences("jan@example.com");
        assertTrue(defaults.channels().email());
        assertTrue(defaults.events().statusChange());

        NotificationPreferencesDto updated = service.updateNotificationPreferences("jan@example.com",
                new NotificationPreferencesDto(new NotificationPreferencesDto.Channels(true, true, false),
                        new NotificationPreferencesDto.Events(false, true, true)));
        assertTrue(updated.channels().push());
        assertFalse(updated.events().statusChange());
        assertTrue(updated.events().weeklyDigest());
    }
}
