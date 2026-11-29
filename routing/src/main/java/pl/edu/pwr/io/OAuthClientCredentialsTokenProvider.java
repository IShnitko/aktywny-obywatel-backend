package pl.edu.pwr.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dostawca tokena OAuth 2.0 Client Credentials dla instytucji (Faza 5).
 * Przepływ: POST {tokenUrl} (form-urlencoded: grant_type=client_credentials,
 * client_id, client_secret, scope) → access_token + expires_in.
 *
 * Cache per (tokenUrl, clientId): token używany do expires_in z zapasem
 * bezpieczeństwa 60 s; wygaśnięcie → pojedyncza, zsynchronizowana odświeżka
 * (thread-safe: żadnych równoległych podwójnych żądań o token).
 * Endpoint tokena musi przejść walidację SSRF przed każdym odświeżeniem.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OAuthClientCredentialsTokenProvider {

    /** Zapas bezpieczeństwa: token traktujemy jako wygasły 60 s przed expires_in. */
    static final long EXPIRY_SAFETY_MARGIN_SECONDS = 60;

    private static final long DEFAULT_EXPIRES_IN_SECONDS = 300;

    private final OutboundHttpClient httpClient;
    private final SsrfGuard ssrfGuard;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final Map<String, CachedToken> cache = new ConcurrentHashMap<>();

    /** Wyjątek autoryzacji OAuth — nie podlega Retry (błąd konfiguracji/sekretu). */
    public static class OAuthTokenException extends RuntimeException {
        public OAuthTokenException(String message) {
            super(message);
        }
    }

    private record CachedToken(String accessToken, Instant expiresAt) {
        boolean usable() {
            return accessToken != null && Instant.now().isBefore(expiresAt);
        }
    }

    /**
     * @return aktualny access token z cache lub po odświeżeniu.
     * @throws OAuthTokenException przy błędnym endpointcie/sekreacie lub blokadzie SSRF
     */
    public String getAccessToken(String tokenUrl, String clientId, String clientSecret, String scope) {
        if (tokenUrl == null || tokenUrl.isBlank()) {
            throw new OAuthTokenException("Brak tokenUrl dla autoryzacji OAUTH_CC");
        }
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            throw new OAuthTokenException("Brak client_id/client_secret dla autoryzacji OAUTH_CC");
        }
        String cacheKey = tokenUrl + "|" + clientId;
        CachedToken cached = cache.get(cacheKey);
        if (cached != null && cached.usable()) {
            return cached.accessToken();
        }
        synchronized (this) {
            // Double-check po wejściu do sekcji krytycznej (inny wątek mógł odświeżyć)
            cached = cache.get(cacheKey);
            if (cached != null && cached.usable()) {
                return cached.accessToken();
            }
            CachedToken fresh = requestToken(tokenUrl, clientId, clientSecret, scope);
            cache.put(cacheKey, fresh);
            return fresh.accessToken();
        }
    }

    /** Wymusza odświeżenie (np. po odpowiedzi 401 od instytucji). */
    public void evict(String tokenUrl, String clientId) {
        cache.remove(tokenUrl + "|" + clientId);
    }

    public int cacheSize() {
        return cache.size();
    }

    private CachedToken requestToken(String tokenUrl, String clientId, String clientSecret, String scope) {
        try {
            ssrfGuard.validate(tokenUrl);
        } catch (SsrfGuard.SsrfBlockedException e) {
            throw new OAuthTokenException("SSRF: " + e.getMessage());
        }
        String form = "grant_type=client_credentials"
                + "&client_id=" + urlEncode(clientId)
                + "&client_secret=" + urlEncode(clientSecret)
                + (scope != null && !scope.isBlank() ? "&scope=" + urlEncode(scope) : "");
        OutboundHttpClient.Response response = httpClient.exchange(new OutboundHttpClient.RequestSpec(
                "POST", tokenUrl, Map.of(), "application/x-www-form-urlencoded", form));
        if (response.transportError()) {
            throw new OAuthTokenException("Endpoint tokena niedostępny: " + response.errorMessage());
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new OAuthTokenException("Autoryzacja OAuth odrzucona przez instytucję (HTTP "
                    + response.statusCode() + ") — sprawdź client_id/client_secret/scope");
        }
        try {
            JsonNode json = objectMapper.readTree(response.body());
            String token = json.path("access_token").asText(null);
            if (token == null || token.isBlank()) {
                throw new OAuthTokenException("Odpowiedź tokena bez access_token (HTTP "
                        + response.statusCode() + ")");
            }
            long expiresIn = json.path("expires_in").asLong(DEFAULT_EXPIRES_IN_SECONDS);
            Instant expiresAt = Instant.now().plusSeconds(Math.max(expiresIn - EXPIRY_SAFETY_MARGIN_SECONDS, 30));
            log.info("OAuth CC: uzyskano token dla client_id={} (expires_in={} s, cache do {})",
                    mask(clientId), expiresIn, expiresAt);
            return new CachedToken(token, expiresAt);
        } catch (OAuthTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new OAuthTokenException("Nieprawidłowa odpowiedź endpointu tokena: " + rootMessage(e));
        }
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String mask(String value) {
        if (value == null || value.length() <= 4) return "****";
        return value.substring(0, 2) + "****";
    }

    private static String rootMessage(Throwable e) {
        String msg = e.getMessage();
        return msg == null ? e.getClass().getSimpleName()
                : (msg.length() > 200 ? msg.substring(0, 200) : msg);
    }
}
