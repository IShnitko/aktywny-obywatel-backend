package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("OAuth 2.0 Client Credentials — cache tokena do expires_in (Faza 5)")
class OAuthClientCredentialsTokenProviderTest {

    private OutboundHttpClient httpClient;
    private SsrfGuard ssrfGuard;
    private OAuthClientCredentialsTokenProvider provider;

    @BeforeEach
    void setUp() {
        httpClient = Mockito.mock(OutboundHttpClient.class);
        ssrfGuard = new SsrfGuard(true, false); // dev: prywatne adresy dozwolone
        provider = new OAuthClientCredentialsTokenProvider(httpClient, ssrfGuard);
    }

    private void stubTokenResponse(String token, long expiresIn) {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200,
                        "{\"access_token\":\"" + token + "\",\"expires_in\":" + expiresIn + "}"));
    }

    @Test
    @DisplayName("Token pobrany z endpointu i zCACHEOWANY — drugie wywołanie bez HTTP")
    void cachesTokenUntilExpiry() {
        stubTokenResponse("token-abc", 3600);

        String first = provider.getAccessToken("http://localhost:8099/oauth/token", "client-1", "secret-1", "reports");
        String second = provider.getAccessToken("http://localhost:8099/oauth/token", "client-1", "secret-1", "reports");

        assertEquals("token-abc", first);
        assertEquals("token-abc", second);
        verify(httpClient, times(1)).exchange(any(OutboundHttpClient.RequestSpec.class));
        assertEquals(1, provider.cacheSize());
    }

    @Test
    @DisplayName("Różne clientId → różne wpisy cache (per instytucja)")
    void separateCacheEntriesPerClient() {
        stubTokenResponse("token-x", 3600);

        provider.getAccessToken("http://localhost:8099/oauth/token", "client-1", "secret-1", null);
        provider.getAccessToken("http://localhost:8099/oauth/token", "client-2", "secret-2", null);

        assertEquals(2, provider.cacheSize());
        verify(httpClient, times(2)).exchange(any(OutboundHttpClient.RequestSpec.class));
    }

    @Test
    @DisplayName("Brak client_id/secret → wyjątek bez wywołania HTTP")
    void rejectsMissingCredentials() {
        assertThrows(OAuthClientCredentialsTokenProvider.OAuthTokenException.class,
                () -> provider.getAccessToken("http://localhost:8099/oauth/token", "", "secret", null));
        assertThrows(OAuthClientCredentialsTokenProvider.OAuthTokenException.class,
                () -> provider.getAccessToken(null, "client", "secret", null));
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
    }

    @Test
    @DisplayName("Endpoint odrzuca autoryzację (401) → OAuthTokenException z opisem")
    void surfacesAuthorizationRejection() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(401, "{\"error\":\"invalid_client\"}", false, null));
        OAuthClientCredentialsTokenProvider.OAuthTokenException e = assertThrows(
                OAuthClientCredentialsTokenProvider.OAuthTokenException.class,
                () -> provider.getAccessToken("http://localhost:8099/oauth/token", "client", "bad-secret", null));
        assertTrue(e.getMessage().contains("401"));
    }

    @Test
    @DisplayName("Żądanie tokena: grant_type=client_credentials jako form-urlencoded")
    void sendsClientCredentialsGrantForm() {
        stubTokenResponse("t", 60);
        provider.getAccessToken("http://localhost:8099/oauth/token", "cid", "cs", "scope-x");

        verify(httpClient, atMost(1)).exchange(any(OutboundHttpClient.RequestSpec.class));
        org.mockito.ArgumentCaptor<OutboundHttpClient.RequestSpec> captor =
                org.mockito.ArgumentCaptor.forClass(OutboundHttpClient.RequestSpec.class);
        verify(httpClient).exchange(captor.capture());
        OutboundHttpClient.RequestSpec spec = captor.getValue();
        assertEquals("POST", spec.method());
        assertEquals("application/x-www-form-urlencoded", spec.contentType());
        assertTrue(spec.body().contains("grant_type=client_credentials"));
        assertTrue(spec.body().contains("client_id=cid"));
        assertTrue(spec.body().contains("scope=scope-x"));
        assertEquals(Map.of(), spec.headers()); // sekrety nie trafiają do nagłówków
    }
}
