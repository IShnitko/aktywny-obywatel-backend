package pl.edu.pwr.io.user;

/**
 * Poziom zaufania konta (Faza 2 – gotowość na e-ID: Login.gov.pl / mObywatel /
 * Nasz Wrocław). EMAIL_VERIFIED ustawiany przy aktywacji konta e-mailem;
 * IDENTITY_VERIFIED po powiązaniu konta z zewnętrzną tożsamością (sub).
 */
public enum TrustLevel {
    EMAIL_VERIFIED,
    IDENTITY_VERIFIED
}
