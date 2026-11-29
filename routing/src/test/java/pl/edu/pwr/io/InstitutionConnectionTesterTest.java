package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("InstitutionConnectionTester — test połączenia z SSRF i autoryzacją (Faza 5)")
class InstitutionConnectionTesterTest {

    private OutboundHttpClient httpClient;
    private OAuthClientCredentialsTokenProvider oauthProvider;
    private Open311Adapter open311Adapter;
    private InstitutionIntegrationRepository integrationRepository;
    private InstitutionConnectionTester tester;

    @BeforeEach
    void setUp() {
        httpClient = Mockito.mock(OutboundHttpClient.class);
        oauthProvider = Mockito.mock(OAuthClientCredentialsTokenProvider.class);
        open311Adapter = Mockito.mock(Open311Adapter.class);
        integrationRepository = Mockito.mock(InstitutionIntegrationRepository.class);
        // dev: prywatne adresy dozwolone (symulator instytucji na localhost)
        tester = new InstitutionConnectionTester(httpClient, oauthProvider, open311Adapter,
                Mockito.mock(InstitutionCredentialsCipher.class), integrationRepository,
                new SsrfGuard(true, false));
        when(integrationRepository.findByDepartmentId(any())).thenReturn(Optional.empty());
    }

    private Department department(String apiUrl) {
        Department d = new Department();
        d.setId(1L);
        d.setName("Zarząd Zieleni Miejskiej we Wrocławiu");
        d.setEmail("zzm@demo.aktywnyobywatel.pl");
        d.setApiUrl(apiUrl);
        return d;
    }

    @Test
    @DisplayName("REST: odpowiedź 200 → dostępne, autoryzacja zaakceptowana, latencja mierzona")
    void restProbeSuccess() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200, "[]"));

        InstitutionConnectionTester.TestResult result = tester.test(department("http://localhost:8099/inbox"));

        assertTrue(result.ok());
        assertTrue(result.reachable());
        assertEquals(Boolean.TRUE, result.authValid());
        assertEquals(200, result.httpStatus());
        assertTrue(result.latencyMs() >= 0);
    }

    @Test
    @DisplayName("REST: 401 → instytucja dostępna, autoryzacja ODRZUCONA")
    void restProbeRejectsBadAuth() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(401, "unauthorized", false, null));

        InstitutionConnectionTester.TestResult result = tester.test(department("http://localhost:8099/inbox"));

        assertFalse(result.ok());
        assertTrue(result.reachable());
        assertEquals(Boolean.FALSE, result.authValid());
        assertTrue(result.message().contains("401"));
    }

    @Test
    @DisplayName("REST: timeout transportowy → instytucja niedostępna (chaos S7: opóźnienie)")
    void transportErrorMeansUnreachable() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.transport("Transport: Read timed out"));

        InstitutionConnectionTester.TestResult result = tester.test(department("http://localhost:8099/inbox"));

        assertFalse(result.ok());
        assertFalse(result.reachable());
        assertNull(result.authValid());
    }

    @Test
    @DisplayName("SSRF prod-guard: apiUrl metadata 169.254.169.254 → blokada, ZERO HTTP")
    void ssrfBlocksMetadataTarget() {
        InstitutionConnectionTester guardedTester = new InstitutionConnectionTester(httpClient,
                oauthProvider, open311Adapter, Mockito.mock(InstitutionCredentialsCipher.class),
                integrationRepository, new SsrfGuard(false, false));

        InstitutionConnectionTester.TestResult result =
                guardedTester.test(department("http://169.254.169.254/latest/meta-data"));

        assertFalse(result.ok());
        assertFalse(result.reachable());
        assertTrue(result.message().contains("SSRF"));
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
    }

    @Test
    @DisplayName("OAUTH_CC: token uzyskany → pełna walidacja autoryzacji (authValid=true)")
    void oauthTokenFlowValidatesAuth() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("REST_PUSH");
        cfg.setAuthType("OAUTH_CC");
        cfg.setTokenUrl("http://localhost:8099/oauth/token");
        cfg.setClientId("client-1");
        when(integrationRepository.findByDepartmentId(1L)).thenReturn(Optional.of(cfg));
        when(oauthProvider.getAccessToken(any(), any(), any(), any())).thenReturn("token-xyz");

        InstitutionConnectionTester.TestResult result = tester.test(department("http://localhost:8099/inbox"));

        assertTrue(result.ok());
        assertTrue(result.authValid());
        verify(oauthProvider).getAccessToken("http://localhost:8099/oauth/token", "client-1", null, null);
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
    }

    @Test
    @DisplayName("OAUTH_CC: odrzucone dane uwierzytelniające → authValid=false")
    void oauthRejectedCredentials() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("REST_PUSH");
        cfg.setAuthType("OAUTH_CC");
        cfg.setTokenUrl("http://localhost:8099/oauth/token");
        cfg.setClientId("client-1");
        when(integrationRepository.findByDepartmentId(1L)).thenReturn(Optional.of(cfg));
        when(oauthProvider.getAccessToken(any(), any(), any(), any()))
                .thenThrow(new OAuthClientCredentialsTokenProvider.OAuthTokenException(
                        "Autoryzacja OAuth odrzucona przez instytucję (HTTP 401)"));

        InstitutionConnectionTester.TestResult result = tester.test(department("http://localhost:8099/inbox"));

        assertFalse(result.ok());
        assertEquals(Boolean.FALSE, result.authValid());
    }

    @Test
    @DisplayName("OPEN311: probe przez katalog usług (services.json)")
    void open311ProbeViaServiceList() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("OPEN311");
        cfg.setAuthType("API_KEY");
        cfg.setPayloadFormat("JSON");
        when(integrationRepository.findByDepartmentId(1L)).thenReturn(Optional.of(cfg));
        when(open311Adapter.fetchServiceList(any(), any(), any())).thenReturn(
                OutboundHttpClient.Response.ok(200, "{\"services\":[]}"));

        InstitutionConnectionTester.TestResult result =
                tester.test(department("http://localhost:8099/georeport/v2"));

        assertTrue(result.ok());
        assertTrue(result.message().contains("200"));
    }

    @Test
    @DisplayName("EMAIL bez apiUrl: kanał e-mail z adresem → ok; bez adresu → błąd")
    void emailChannelCheckedByEmailPresence() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("EMAIL");
        cfg.setAuthType("NONE");
        when(integrationRepository.findByDepartmentId(1L)).thenReturn(Optional.of(cfg));

        InstitutionConnectionTester.TestResult withEmail = tester.test(department(null));
        assertTrue(withEmail.ok());
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));

        Department noEmail = department(null);
        noEmail.setEmail(null);
        InstitutionConnectionTester.TestResult without = tester.test(noEmail);
        assertFalse(without.ok());
    }

    @Test
    @DisplayName("Brak apiUrl i adaptera REST → jawnie opisany błąd konfiguracji")
    void missingApiUrlExplained() {
        InstitutionConnectionTester.TestResult result = tester.test(department(null));
        assertFalse(result.ok());
        assertTrue(result.message().contains("apiUrl"));
    }
}
