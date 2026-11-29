package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.AuditLog;
import pl.edu.pwr.io.user.AuditLogRepository;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class UserPrivacyService {
    private final UserRepository userRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final NotificationPreferencesRepository notificationPreferencesRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

    public Long anonymizeByEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException("User not found", HttpStatus.NOT_FOUND));

        if (user.getAnonymizedAt() != null) {
            return user.getId();
        }

        verificationTokenRepository.deleteByUser_Id(user.getId());
        passwordResetTokenRepository.deleteByUser_Id(user.getId());
        notificationPreferencesRepository.deleteById(user.getId());
        user.setEmail("anonymized-" + user.getId() + "@anonymized.invalid");
        user.setPhoneNumberHash("anonymized-" + UUID.randomUUID());
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setFirstName(null);
        user.setLastName(null);
        user.setVerified(false);
        user.setAdmin(false);
        user.setUserProfile(null);
        user.setAnonymizedAt(Instant.now());
        userRepository.save(user);

        AuditLog auditLog = new AuditLog();
        auditLog.setSubjectId(user.getId());
        auditLog.setAction("RODO_ANONYMIZATION");
        auditLogRepository.save(auditLog);
        return user.getId();
    }
}
