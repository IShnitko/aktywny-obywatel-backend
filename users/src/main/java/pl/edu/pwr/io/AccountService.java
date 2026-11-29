package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.PasswordResetRequestedEvent;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Zarządzanie kontem: reset hasła, zmiana hasła, edycja profilu,
 * preferencje powiadomień oraz widok użytkowników dla administratora.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AccountService {
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,}$");
    private static final long RESET_TOKEN_TTL_MINUTES = 60;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final NotificationPreferencesRepository notificationPreferencesRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final PhoneHasher phoneHasher;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Zawsze kończy się cicho, aby nie ujawniać, czy konto istnieje (ochrona przed enumeracją). */
    public void requestPasswordReset(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase();
        userRepository.findByEmail(normalized)
                .filter(user -> user.getAnonymizedAt() == null && user.isVerified())
                .ifPresent(user -> {
                    passwordResetTokenRepository.deleteByUser_Id(user.getId());
                    passwordResetTokenRepository.flush();

                    byte[] random = new byte[32];
                    secureRandom.nextBytes(random);
                    String rawToken = HexFormat.of().formatHex(random);

                    PasswordResetToken token = new PasswordResetToken();
                    token.setUser(user);
                    token.setTokenHash(sha256(rawToken));
                    token.setExpiresAt(Instant.now().plus(RESET_TOKEN_TTL_MINUTES, ChronoUnit.MINUTES));
                    passwordResetTokenRepository.save(token);

                    eventPublisher.publishEvent(new PasswordResetRequestedEvent(user.getEmail(), rawToken));
                });
    }

    public void confirmPasswordReset(String rawToken, String newPassword) {
        validatePassword(newPassword);
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException("Nieprawidłowy lub wygasły token", HttpStatus.BAD_REQUEST);
        }
        PasswordResetToken token = passwordResetTokenRepository.findByTokenHash(sha256(rawToken))
                .orElseThrow(() -> new BusinessException("Nieprawidłowy lub wygasły token", HttpStatus.BAD_REQUEST));

        if (token.getExpiresAt().isBefore(Instant.now())) {
            passwordResetTokenRepository.delete(token);
            throw new BusinessException("Nieprawidłowy lub wygasły token", HttpStatus.BAD_REQUEST);
        }

        User user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        passwordResetTokenRepository.delete(token);
    }

    public void changePassword(String email, String currentPassword, String newPassword) {
        User user = findActiveUser(email);
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException("Aktualne hasło jest nieprawidłowe", HttpStatus.BAD_REQUEST);
        }
        validatePassword(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    public UserProfileDto updateProfile(String email, UpdateProfileRequestDto request) {
        User user = findActiveUser(email);

        if (request.email() != null && !request.email().isBlank()
                && !request.email().trim().equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException("Zmiana adresu email nie jest obsługiwana", HttpStatus.BAD_REQUEST);
        }
        if (request.firstName() != null) {
            if (request.firstName().isBlank()) {
                throw new BusinessException("Imię jest wymagane", HttpStatus.BAD_REQUEST);
            }
            user.setFirstName(request.firstName().trim());
        }
        if (request.lastName() != null) {
            if (request.lastName().isBlank()) {
                throw new BusinessException("Nazwisko jest wymagane", HttpStatus.BAD_REQUEST);
            }
            user.setLastName(request.lastName().trim());
        }
        if (request.phone() != null && !request.phone().isBlank()) {
            String phoneHash = phoneHasher.hash(
                    AuthService.validatePhoneNumber(request.phone()));
            if (!phoneHash.equals(user.getPhoneNumberHash()) && userRepository.existsByPhoneNumberHash(phoneHash)) {
                throw new BusinessException("Ten numer telefonu jest już zajęty", HttpStatus.CONFLICT);
            }
            user.setPhoneNumberHash(phoneHash);
        }

        User saved = userRepository.save(user);
        return new UserProfileDto(saved.getId(), saved.getEmail(), saved.getFirstName(), saved.getLastName(),
                saved.isVerified(), saved.isAdmin());
    }

    @Transactional(readOnly = true)
    public NotificationPreferencesDto getNotificationPreferences(String email) {
        User user = findActiveUser(email);
        NotificationPreferences prefs = notificationPreferencesRepository.findById(user.getId())
                .orElseGet(() -> new NotificationPreferences(user.getId()));
        return toDto(prefs);
    }

    public NotificationPreferencesDto updateNotificationPreferences(String email, NotificationPreferencesDto request) {
        if (request == null || request.channels() == null || request.events() == null) {
            throw new BusinessException("Nieprawidłowe preferencje powiadomień", HttpStatus.BAD_REQUEST);
        }
        User user = findActiveUser(email);
        NotificationPreferences prefs = notificationPreferencesRepository.findById(user.getId())
                .orElseGet(() -> new NotificationPreferences(user.getId()));
        prefs.setChannelPush(request.channels().push());
        prefs.setChannelInApp(request.channels().inApp());
        prefs.setEventStatusChange(request.events().statusChange());
        prefs.setEventAuthorityReply(request.events().authorityReply());
        prefs.setEventWeeklyDigest(request.events().weeklyDigest());
        return toDto(notificationPreferencesRepository.save(prefs));
    }

    /** Lista aktywnych (nieanonimizowanych) użytkowników; liczba zgłoszeń uzupełniana jest przez wywołującego. */
    @Transactional(readOnly = true)
    public List<User> listActiveUsers(String role) {
        return userRepository.findAll().stream()
                .filter(user -> user.getAnonymizedAt() == null)
                .filter(user -> role == null || role.isBlank()
                        || (user.isAdmin() ? "admin" : "user").equalsIgnoreCase(role))
                .toList();
    }

    @Transactional(readOnly = true)
    public User getUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new BusinessException("User not found", HttpStatus.NOT_FOUND));
    }

    private User findActiveUser(String email) {
        return userRepository.findByEmail(email)
                .filter(user -> user.getAnonymizedAt() == null)
                .orElseThrow(() -> new BusinessException("User not found", HttpStatus.NOT_FOUND));
    }

    private static void validatePassword(String password) {
        if (password == null || !PASSWORD_PATTERN.matcher(password).matches()) {
            throw new BusinessException("Hasło musi mieć co najmniej 8 znaków oraz zawierać literę i cyfrę",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private static NotificationPreferencesDto toDto(NotificationPreferences prefs) {
        return new NotificationPreferencesDto(
                new NotificationPreferencesDto.Channels(true, prefs.isChannelPush(), prefs.isChannelInApp()),
                new NotificationPreferencesDto.Events(prefs.isEventStatusChange(), prefs.isEventAuthorityReply(),
                        prefs.isEventWeeklyDigest()));
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
