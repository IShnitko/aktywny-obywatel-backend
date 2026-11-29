package pl.edu.pwr.io.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Fail-fast dla profilu prod (Faza 2 / Invariant 4): aplikacja PRZERYWA start,
 * gdy brakuje krytycznych zmiennych środowiskowych (sekret JWT, dane Bazy,
 * hasło keystore, klucz AES kredencji, poświadczenia MinIO, konfiguracja OIDC
 * przy włączeniu e-ID, flaga Secure ciasteczek).
 *
 * Nierozwiązany placeholder „${VAR}" (brak zmiennej) skutkuje null z getProperty –
 * wykrywany jako „brakujący".
 */
@Component
@org.springframework.context.annotation.Profile("prod")
@Slf4j
public class ProductionPropertiesGuard implements InitializingBean {

    private final Environment env;

    public ProductionPropertiesGuard(Environment env) {
        this.env = env;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> missing = new ArrayList<>();

        require(missing, "spring.datasource.url", "SPRING_DATASOURCE_URL");
        require(missing, "spring.datasource.username", "SPRING_DATASOURCE_USERNAME");
        require(missing, "spring.datasource.password", "SPRING_DATASOURCE_PASSWORD");

        // Faza 6: hasło keystore wymagane TYLKO gdy backend sam kończy TLS
        // (server.ssl.enabled=true, default). Przy SERVER_SSL_ENABLED=false TLS
        // kończy reverse-proxy (nginx), a backend działa po HTTP w sieci docker.
        boolean sslEnabled = Boolean.parseBoolean(env.getProperty("server.ssl.enabled", "true"));
        if (sslEnabled) {
            require(missing, "server.ssl.key-store-password", "SERVER_SSL_KEY_STORE_PASSWORD");
        }

        String jwtSecret = env.getProperty("jwt.secret");
        if (isMissing(jwtSecret)) {
            missing.add("jwt.secret (JWT_SECRET)");
        } else if (jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            missing.add("jwt.secret (JWT_SECRET) – musi mieć min. 32 bajty");
        }

        if (isMissing(env.getProperty("app.cors.allowed-origins"))) {
            missing.add("app.cors.allowed-origins (APP_CORS_ALLOWED_ORIGINS) – jawna lista originów");
        }

        boolean cookieSecure = Boolean.parseBoolean(env.getProperty("app.cookie.secure"));
        if (!cookieSecure) {
            missing.add("app.cookie.secure (APP_COOKIE_SECURE) – w prod musi być true (ciasteczka Secure)");
        }

        // Poświadczenia MinIO wymagane, gdy magazyn MinIO włączony
        boolean minioEnabled = Boolean.parseBoolean(env.getProperty("minio.enabled"));
        if (minioEnabled) {
            if (isMissing(env.getProperty("minio.access-key"))) {
                missing.add("minio.access-key (MINIO_ACCESS_KEY)");
            }
            if (isMissing(env.getProperty("minio.secret-key"))) {
                missing.add("minio.secret-key (MINIO_SECRET_KEY)");
            }
        }

        // Klucz AES-256-GCM dla szyfrowania danych instytucji (aktywna wersja)
        String activeVersion = env.getProperty("security.credentials.active-key-version", "1");
        if (isMissing(env.getProperty("security.credentials.keys.v" + activeVersion))) {
            missing.add("security.credentials.keys.v" + activeVersion
                    + " (CREDENTIALS_AES_KEY_V" + activeVersion + ") – klucz AES-256 (32 bajty Base64)");
        }

        // OIDC (e-ID): gdy włączone – pełna konfiguracja providera wymagana
        if (Boolean.parseBoolean(env.getProperty("security.oidc.enabled"))) {
            require(missing, "security.oidc.client-id", "OIDC_CLIENT_ID");
            require(missing, "security.oidc.client-secret", "OIDC_CLIENT_SECRET");
            require(missing, "security.oidc.issuer-uri", "OIDC_ISSUER_URI");
        }

        if (!missing.isEmpty()) {
            String message = "START WSTRZYMANY (fail-fast): brakuje krytycznych zmiennych "
                    + "środowiskowych profilu prod: " + String.join("; ", missing);
            log.error(message);
            throw new IllegalStateException(message);
        }
        log.info("ProductionPropertiesGuard: krytyczne zmienne środowiskowe obecne – start dozwolony");
    }

    private void require(List<String> missing, String property, String envVar) {
        if (isMissing(env.getProperty(property))) {
            missing.add(property + " (" + envVar + ")");
        }
    }

    /** Nierozwiązany placeholder / pusta wartość = brakująca. */
    private static boolean isMissing(String value) {
        return value == null || value.isBlank() || value.contains("${");
    }
}
