package pl.edu.pwr.io.user;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(unique = true, nullable = false)
    private String phoneNumberHash;

    @Column(nullable = false)
    private String passwordHash;

    private String firstName;
    private String lastName;

    private boolean isVerified;
    private boolean isAdmin;

    /** Rola moderatora treści społecznościowych (WF-80). */
    private boolean isModerator;

    /** Blokada konta przez administratora (WF-24) – uniemożliwia logowanie. */
    private boolean isBlocked;

    /** Konto po anonimizacji (RODO, art. 17 – Faza 4): bez PII, tylko pjoszony
     *  identyfikator dla spójności dyskusji i księgi punktów. */
    @Column(name = "anonymized", nullable = false)
    private boolean anonymized = false;

    /** Poziom zaufania konta (Faza 2): EMAIL_VERIFIED | IDENTITY_VERIFIED. */
    @Enumerated(EnumType.STRING)
    @Column(name = "trust_level", nullable = false)
    private TrustLevel trustLevel = TrustLevel.EMAIL_VERIFIED;

    /** Identyfikator podmiotu (sub) z zewnętrznego IdP (OIDC) – null dla konta lokalnego. */
    @Column(name = "oidc_subject")
    private String oidcSubject;

    /** Identyfikator providera OIDC (np. login.gov.pl, mobywatel) – null dla konta lokalnego. */
    @Column(name = "oidc_provider")
    private String oidcProvider;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "profile_id", referencedColumnName = "id")
    private UserProfile userProfile;
}