package pl.edu.pwr.io.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

/**
 * Rejestracja providera OIDC (Faza 2 – gotowość na e-ID: Login.gov.pl /
 * mObywatel / Nasz Wrocław). Bean powstaje WYŁĄCZNIE gdy security.oidc.enabled=true;
 * wtedy issuer-uri + client-id + client-secret są wymagane (fail-fast sprawdza
 * ProductionPropertiesGuard). Discovery: ClientRegistrations.fromIssuerLocation
 * pobiera konfigurację z /.well-known/openid-configuration.
 */
@Configuration
@ConditionalOnProperty(name = "security.oidc.enabled", havingValue = "true")
public class OidcClientConfig {

    @Bean
    public InMemoryClientRegistrationRepository clientRegistrationRepository(
            @Value("${security.oidc.issuer-uri}") String issuerUri,
            @Value("${security.oidc.client-id}") String clientId,
            @Value("${security.oidc.client-secret}") String clientSecret) {
        ClientRegistration registration = ClientRegistrations.fromIssuerLocation(issuerUri)
                .registrationId("municipality")
                .clientId(clientId)
                .clientSecret(clientSecret)
                .scope("openid", "profile", "email")
                .build();
        return new InMemoryClientRegistrationRepository(registration);
    }
}
