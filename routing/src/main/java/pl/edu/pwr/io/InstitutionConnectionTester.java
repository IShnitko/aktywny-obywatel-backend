package pl.edu.pwr.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Tester połączenia z systemem zewnętrznym instytucji (Faza 5) —
 * podstawa endpointa POST /api/admin/institutions/{id}/test-connection.
 *
 * Weryfikuje DOSTĘPNOŚĆ i WAŻNOŚĆ AUTORYZACJI:
 *  - SSRF guard przed jakimkolwiek wywołaniem (loopback/RFC1918/metadata/https-only),
 *  - OAUTH_CC  — pełna walidacja autoryzacji: żądanie tokena client_credentials
 *    (niepoprawny client_id/secret → authValid=false),
 *  - OPEN311   — GET /services.{fmt} (katalog usług GeoReport v2),
 *  - REST_PUSH/TEMPLATE — GET apiUrl z nagłówkiem X-Api-Key / Bearer
 *    (200/405 → dostępne; 401/403 → autoryzacja odrzucona),
 *  - EMAIL     — kontrola obecności adresu (bez wywołania HTTP).
 *
 * Wynik zawiera latencję (ms) i status HTTP; sekrety NIGDY nie wracają w wyniku.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class InstitutionConnectionTester {

    /** Wynik testu połączenia (sekrety nigdy nie trafiają do wyniku). */
    public record TestResult(
            boolean ok,
            boolean reachable,
            Boolean authValid,   // null = nie da się jednoznacznie ocenić
            Integer httpStatus,
            long latencyMs,
            String target,
            String message) {}

    private final OutboundHttpClient httpClient;
    private final OAuthClientCredentialsTokenProvider oauthProvider;
    private final Open311Adapter open311Adapter;
    private final InstitutionCredentialsCipher credentialsCipher;
    private final InstitutionIntegrationRepository integrationRepository;
    private final SsrfGuard ssrfGuard;

    public TestResult test(Department department) {
        InstitutionIntegration cfg = integrationRepository
                .findByDepartmentId(department.getId()).orElse(null);

        String adapterType = cfg != null && cfg.getAdapterType() != null
                ? cfg.getAdapterType() : "REST_PUSH";
        String authType = cfg != null && cfg.getAuthType() != null ? cfg.getAuthType() : "API_KEY";
        boolean oauth = "OAUTH_CC".equals(authType);
        boolean xml = cfg != null && "XML".equalsIgnoreCase(cfg.getPayloadFormat());

        // Kanał e-mail bez apiUrl: kontrola obecności adresu (bez wywołania HTTP)
        if ("EMAIL".equals(adapterType) && isBlank(department.getApiUrl())) {
            boolean hasEmail = !isBlank(department.getEmail());
            return new TestResult(hasEmail, hasEmail, null, null, 0, null,
                    hasEmail ? "Kanał e-mail skonfigurowany (" + department.getEmail() + ")"
                            : "Brak adresu apiUrl i e-mail instytucji");
        }

        String target = oauth ? cfg.getTokenUrl() : department.getApiUrl();
        if (isBlank(target)) {
            return new TestResult(false, false, null, null, 0, null,
                    "Brak adresu " + (oauth ? "tokenUrl (OAUTH_CC)" : "apiUrl") + " instytucji");
        }

        // SSRF guard przed jakimkolwiek wywołaniem wychodzącym
        try {
            ssrfGuard.validate(target);
        } catch (SsrfGuard.SsrfBlockedException e) {
            log.warn("Test połączenia {}: blokada SSRF: {}", department.getName(), e.getMessage());
            return new TestResult(false, false, null, null, 0, stripQuery(target),
                    "SSRF: " + e.getMessage());
        }

        long start = System.currentTimeMillis();

        // OAUTH_CC: pełna walidacja autoryzacji = uzyskanie tokena client_credentials
        if (oauth) {
            String secret = resolveSecret(cfg, true);
            try {
                oauthProvider.getAccessToken(cfg.getTokenUrl(), cfg.getClientId(), secret, cfg.getScope());
                return new TestResult(true, true, true, 200, elapsed(start), stripQuery(target),
                        "Endpoint tokena dostępny — autoryzacja OAuth client_credentials poprawna");
            } catch (OAuthClientCredentialsTokenProvider.OAuthTokenException e) {
                boolean endpointUnreachable = e.getMessage() != null
                        && e.getMessage().contains("niedostępny");
                return new TestResult(false, !endpointUnreachable, endpointUnreachable ? null : false,
                        null, elapsed(start), stripQuery(target), e.getMessage());
            }
        }

        String secret = resolveSecret(cfg, false);
        OutboundHttpClient.Response response = probe(adapterType, xml, department.getApiUrl(), secret);

        long latency = elapsed(start);
        boolean reachable = !response.transportError() && response.statusCode() > 0;
        Boolean authValid = reachable
                ? (response.statusCode() >= 200 && response.statusCode() < 300 ? Boolean.TRUE
                        : (response.statusCode() == 401 || response.statusCode() == 403 ? Boolean.FALSE
                                : null))
                : null;
        boolean ok = reachable && (authValid == null || authValid);
        String message = buildMessage(adapterType, response, reachable, authValid);
        log.info("Test połączenia '{}': ok={}, status={}, latencja={} ms",
                department.getName(), ok, response.statusCode(), latency);
        return new TestResult(ok, reachable, authValid,
                response.statusCode() > 0 ? response.statusCode() : null, latency,
                stripQuery(department.getApiUrl()), message);
    }

    private OutboundHttpClient.Response probe(String adapterType, boolean xml, String apiUrl, String secret) {
        Map<String, String> headers = secret != null && !secret.isBlank()
                ? Map.of("X-Api-Key", secret) : Map.of();
        if ("OPEN311".equals(adapterType)) {
            return open311Adapter.fetchServiceList(apiUrl, xml ? "XML" : "JSON", null);
        }
        // REST_PUSH / TEMPLATE: lekki GET apiUrl (jak inspekcja inboxu instytucji);
        // 405 Method Not Allowed też oznacza dostępność (endpoint tylko-POST).
        return httpClient.exchange(new OutboundHttpClient.RequestSpec("GET", apiUrl, headers, null, null));
    }

    private String buildMessage(String adapterType, OutboundHttpClient.Response response,
                                boolean reachable, Boolean authValid) {
        if (response.transportError()) {
            return "Brak odpowiedzi od instytucji: " + response.errorMessage();
        }
        if (!reachable) {
            return "Instytucja nie odpowiedziała (brak statusu HTTP)";
        }
        if (Boolean.TRUE.equals(authValid)) {
            return "Połączenie OK — instytucja odpowiedziała HTTP " + response.statusCode()
                    + " (autoryzacja " + (secretSent(response) ? "zaakceptowana" : "nieweryfikowalna") + ")";
        }
        if (Boolean.FALSE.equals(authValid)) {
            return "Instytucja dostępna (HTTP " + response.statusCode()
                    + "), ale autoryzacja ODRZUCONA (401/403) — sprawdź sekret wychodzący";
        }
        return "Instytucja odpowiedziała HTTP " + response.statusCode()
                + " — dostępność potwierdzona, autoryzacja niejednoznaczna";
    }

    private boolean secretSent(OutboundHttpClient.Response response) {
        return response.statusCode() >= 200 && response.statusCode() < 300;
    }

    /**
     * Rozszyfrowanie sekretu: JSON {"apiKey"|"clientSecret"} lub surowa wartość (legacy).
     * @param oauth true = clientSecret (OAuth), false = apiKey (X-Api-Key)
     */
    private String resolveSecret(InstitutionIntegration cfg, boolean oauth) {
        if (cfg == null || isBlank(cfg.getCredentialsEnc())) {
            return null;
        }
        try {
            String json = credentialsCipher.decrypt(cfg.getCredentialsEnc());
            try {
                JsonNode node = new ObjectMapper().readTree(json);
                String secret = oauth ? node.path("clientSecret").asText(null)
                        : node.path("apiKey").asText(null);
                return (secret != null && !secret.isBlank()) ? secret : json;
            } catch (Exception ignore) {
                return json; // surowa wartość (legacy format V26)
            }
        } catch (Exception e) {
            log.error("Nie udało się odszyfrować sekretu do testu połączenia: {}", e.getMessage());
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String stripQuery(String url) {
        if (url == null) return null;
        int q = url.indexOf('?');
        return q > 0 ? url.substring(0, q) : url;
    }

    private static long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }
}
