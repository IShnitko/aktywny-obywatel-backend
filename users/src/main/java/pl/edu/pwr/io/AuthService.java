package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.ConsentService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@Transactional
public class AuthService {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+[1-9]\\d{9,14}$"); //E.164
    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final ConsentService consentService;

    public AuthService(
            UserRepository userRepository,
            VerificationTokenRepository verificationTokenRepository,
            ConsentService consentService,
            PasswordEncoder PasswordEncoder
    ) {
        this.userRepository = userRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.consentService = consentService;
        passwordEncoder = PasswordEncoder;
    }

    public static String validateEmail(String email) {
        String cleanEmail = email.trim().toLowerCase();
        if (!EMAIL_PATTERN.matcher(cleanEmail).matches()) {
            log.warn("Invalid email: {}", email);
            throw new BusinessException("Nieprawidłowy adres email", HttpStatus.BAD_REQUEST);
        }
        return cleanEmail;
    }

    public static String validatePhoneNumber(String phoneNumber) {
        String cleanPhoneNumber = phoneNumber.trim();
        if (!PHONE_PATTERN.matcher(cleanPhoneNumber).matches()) {
            log.warn("Invalid phone number: {}", phoneNumber);
            throw new BusinessException("Nieprawidłowy numer telefonu", HttpStatus.BAD_REQUEST);
        }
        return cleanPhoneNumber;
    }

    public static String hashNumber(String phoneNumber) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            byte[] encodedHash = md5.digest(phoneNumber.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder(2 * encodedHash.length);
            for (byte b : encodedHash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            log.error("Error hashing phone number", e);
            throw new RuntimeException("Error hashing number", e);
        }
    }

    public RegisterUserResponseDto register(RegisterUserRequestDto request) {
        if (request.email() == null || request.email().isBlank()) {
            log.error("Empty email");
            throw new BusinessException("Adres email jest wymagany", HttpStatus.BAD_REQUEST);
        }
        if (request.phoneNumber() == null || request.phoneNumber().isBlank()) {
            log.error("Empty phone number");
            throw new BusinessException("Numer telefonu jest wymagany", HttpStatus.BAD_REQUEST);
        }
        if (request.password() == null || request.password().isBlank()) {
            log.error("Empty password");
            throw new BusinessException("Hasło jest wymagane", HttpStatus.BAD_REQUEST);
        }
        if (request.firstName() == null || request.firstName().isBlank()) {
            log.error("Empty first name");
            throw new BusinessException("Imię jest wymagane", HttpStatus.BAD_REQUEST);
        }
        if (request.lastName() == null || request.lastName().isBlank()) {
            log.error("Empty last name");
            throw new BusinessException("Nazwisko jest wymagane", HttpStatus.BAD_REQUEST);
        }

        String email = validateEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            log.error("Email already exists: {}", request.email());
            throw new BusinessException("Ten adres email jest już zajęty", HttpStatus.CONFLICT);
        }

        String phoneNumber = validatePhoneNumber(request.phoneNumber());
        String phoneHash = hashNumber(phoneNumber);
        if (userRepository.existsByPhoneNumberHash(phoneHash)) {
            log.error("Phone number already exists: {}", phoneNumber);
            throw new BusinessException("Ten numer telefonu jest już zajęty", HttpStatus.CONFLICT);
        }

        String encodedPassword = passwordEncoder.encode(request.password());

        User user = new User();
        user.setEmail(email);
        user.setPhoneNumberHash(phoneHash);
        user.setPasswordHash(encodedPassword);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setVerified(false);
        user.setAdmin(false);

        User savedUser = userRepository.save(user);

        // Faza 4 (RODO art. 7): zgody początkowe — regulamin + polityka prywatności
        // w wersjach z konfiguracji (legal.*).
        consentService.recordRegistrationConsents(savedUser.getId());

        VerificationToken verificationToken = new VerificationToken();
        verificationToken.setUser(savedUser);
        verificationToken.setToken(UUID.randomUUID().toString());
        verificationToken.setExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
        VerificationToken savedToken = verificationTokenRepository.save(verificationToken);

        return new RegisterUserResponseDto(savedUser.getId(), savedToken.getToken());
    }

    public void verify(String token) throws BusinessException {
        VerificationToken verificationToken = verificationTokenRepository.findByToken(token)
                .orElseThrow(() -> new BusinessException("Bad Token", HttpStatus.BAD_REQUEST));

        if (verificationToken.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Token expired", HttpStatus.BAD_REQUEST);
        }

        User user = verificationToken.getUser();
        user.setVerified(true);
        userRepository.save(user);
        verificationTokenRepository.delete(verificationToken);
    }

    public UserProfileDto getUserProfile(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException("User not found", HttpStatus.NOT_FOUND));

        return new UserProfileDto(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.isVerified(),
                user.isAdmin(),
                user.isModerator()
        );
    }

    public UserProfileDto getUserProfileById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new BusinessException("User not found", HttpStatus.NOT_FOUND));

        return new UserProfileDto(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.isVerified(),
                user.isAdmin(),
                user.isModerator()
        );
    }
}