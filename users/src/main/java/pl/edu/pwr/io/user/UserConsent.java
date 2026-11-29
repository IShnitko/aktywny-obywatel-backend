package pl.edu.pwr.io.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Wersjonowana zgoda użytkownika (Faza 4, RODO — art. 7): regulamin
 * (TERMS_OF_SERVICE), polityka prywatności (PRIVACY_POLICY) oraz zasady
 * bezpieczeństwa (SAFETY_RULES). Historia akceptacji zachowana — każdy wiersz
 * to akceptacja konkretnej wersji dokumentu.
 */
@Entity
@Table(name = "user_consents",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_user_consents", columnNames = {"user_id", "consent_type", "document_version"}))
@Data
@NoArgsConstructor
public class UserConsent {

    public static final String TERMS_OF_SERVICE = "TERMS_OF_SERVICE";
    public static final String PRIVACY_POLICY = "PRIVACY_POLICY";
    public static final String SAFETY_RULES = "SAFETY_RULES";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "consent_type", nullable = false, length = 32)
    private String consentType;

    @Column(name = "document_version", nullable = false, length = 32)
    private String documentVersion;

    @Column(name = "accepted_at", nullable = false)
    private LocalDateTime acceptedAt;

    @PrePersist
    void onCreate() {
        if (this.acceptedAt == null) {
            this.acceptedAt = LocalDateTime.now();
        }
    }

    public UserConsent(Long userId, String consentType, String documentVersion) {
        this.userId = userId;
        this.consentType = consentType;
        this.documentVersion = documentVersion;
    }
}
