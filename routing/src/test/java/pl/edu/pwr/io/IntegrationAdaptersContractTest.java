package pl.edu.pwr.io;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IntegrationAdaptersContractTest {
    private WireMockServer institution;
    private OutboundUrlPolicy urlPolicy;

    @BeforeEach
    void startInstitutionMock() {
        institution = new WireMockServer(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"));
        institution.start();
        urlPolicy = new OutboundUrlPolicy("127.0.0.1");
    }

    @AfterEach
    void stopInstitutionMock() {
        institution.stop();
    }

    @Test
    void restPushAuthenticatesAndUsesAStableIdempotencyKey() {
        institution.stubFor(post(urlEqualTo("/push")).willReturn(aResponse().withStatus(204)));
        DepartmentPushClient client = pushClient(CircuitBreaker.ofDefaults("push-contract"));
        String url = institutionUrl("/push");
        Map<String, Object> payload = Map.of("complaintId", 42, "category", "roads");

        assertTrue(client.push(url, payload));
        assertTrue(client.push(url, payload));

        institution.verify(2, postRequestedFor(urlEqualTo("/push"))
                .withHeader("X-Api-Key", equalTo("outbound-key"))
                .withHeader("Idempotency-Key", equalTo("complaint:42:CREATE"))
                .withRequestBody(matchingJsonPath("$.complaintId", equalTo("42"))));
    }

    @Test
    void restPullSendsDepartmentApiKeyAndReturnsPayload() {
        institution.stubFor(get(urlPathEqualTo("/api/complaints"))
                .withQueryParam("status", equalTo("ROUTED"))
                .willReturn(okJson("[{\"id\":42}]")));
        DepartmentPullClient client = new DepartmentPullClient(urlPolicy);

        String response = client.pull(institutionUrl("/api/complaints?status=ROUTED"), "department-key");

        assertEquals("[{\"id\":42}]", response);
        institution.verify(getRequestedFor(urlPathEqualTo("/api/complaints"))
                .withHeader("X-Api-Key", equalTo("department-key")));
    }

    @Test
    void open311UsesOAuthClientCredentialsAndGeoReportFormFields() {
        institution.stubFor(post(urlEqualTo("/oauth/token"))
                .withBasicAuth("client-id", "client-secret")
                .withRequestBody(containing("grant_type=client_credentials"))
                .willReturn(okJson("{\"access_token\":\"institution-token\",\"token_type\":\"Bearer\"}")));
        institution.stubFor(post(urlEqualTo("/open311/requests.json"))
                .withHeader("Authorization", equalTo("Bearer institution-token"))
                .withHeader("Idempotency-Key", equalTo("complaint:42:OPEN311"))
                .withHeader("Content-Type", containing("application/x-www-form-urlencoded"))
                .withRequestBody(containing("service_code=roads"))
                .withRequestBody(containing("address_string=Main+Street"))
                .willReturn(okJson("[{\"service_request_id\":\"r-42\"}]")));

        Open311GeoReportClient client =
                new Open311GeoReportClient(urlPolicy, new OAuth2ClientCredentialsTokenProvider(urlPolicy));
        boolean result = client.submit(
                institutionUrl("/open311/requests.json"),
                institutionUrl("/oauth/token"),
                "client-id",
                "client-secret",
                "reports.write",
                new Open311GeoReportClient.Open311Request(
                        "roads", "Pothole", "Main Street", "51.1", "17.0", "complaint:42:OPEN311"));

        assertTrue(result);
        institution.verify(postRequestedFor(urlEqualTo("/oauth/token"))
                .withHeader("Authorization", equalTo("Basic Y2xpZW50LWlkOmNsaWVudC1zZWNyZXQ="))
                .withRequestBody(containing("scope=reports.write")));
        institution.verify(postRequestedFor(urlEqualTo("/open311/requests.json"))
                .withRequestBody(containing("lat=51.1"))
                .withRequestBody(containing("long=17.0")));
    }

    @Test
    void dispatcherLoadsOpen311SecretByReferenceAndSelectsTheAdapter() {
        DepartmentPushClient restPush = mock(DepartmentPushClient.class);
        Open311GeoReportClient open311 = mock(Open311GeoReportClient.class);
        MockEnvironment environment = new MockEnvironment()
                .withProperty("integration.oauth.secrets.city", "client-secret");
        DepartmentIntegrationDispatcher dispatcher =
                new DepartmentIntegrationDispatcher(restPush, open311, environment);
        Department department = new Department();
        department.setName("Roads");
        department.setIntegrationType("OPEN311_GEOREPORT_V2");
        department.setApiUrl(institutionUrl("/open311/requests.json"));
        department.setOauthTokenUrl(institutionUrl("/oauth/token"));
        department.setOauthClientId("client-id");
        department.setOauthSecretReference("city");
        department.setOpen311ServiceCode("roads");
        when(open311.submit(anyString(), anyString(), anyString(), anyString(), any(), any())).thenReturn(true);

        assertTrue(dispatcher.push(department, Map.of(
                "complaintId", 42, "category", "roads", "address", "Main Street")));

        verify(open311).submit(
                eq(department.getApiUrl()),
                eq(department.getOauthTokenUrl()),
                eq("client-id"),
                eq("client-secret"),
                isNull(),
                argThat(request -> request.idempotencyKey().equals("complaint:42:OPEN311")));
        verifyNoInteractions(restPush);
    }

    @Test
    void outboundAllowlistBlocksUnapprovedHosts() {
        DepartmentPushClient client = pushClient(CircuitBreaker.ofDefaults("push-ssrf"));
        Map<String, Object> payload = Map.of("complaintId", 42);

        assertFalse(client.push("http://localhost:" + institution.port() + "/push", payload));
        assertFalse(client.push("http://user@127.0.0.1:" + institution.port() + "/push", payload));
        assertEquals(0, institution.getAllServeEvents().size());
    }

    @Test
    void circuitBreakerStopsRepeated503Requests() {
        institution.stubFor(post(urlEqualTo("/push")).willReturn(aResponse().withStatus(503)));
        CircuitBreaker breaker = CircuitBreaker.of("push-503", CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .minimumNumberOfCalls(2)
                .slidingWindowSize(2)
                .waitDurationInOpenState(Duration.ofMinutes(1))
                .build());
        DepartmentPushClient client = pushClient(breaker);
        Map<String, Object> payload = Map.of("complaintId", 7);
        String url = institutionUrl("/push");

        assertFalse(client.push(url, payload));
        assertFalse(client.push(url, payload));
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        assertFalse(client.push(url, payload));

        institution.verify(2, postRequestedFor(urlEqualTo("/push")));
    }

    @Test
    void slowPushTimesOutAtFiveSeconds() {
        institution.stubFor(post(urlEqualTo("/slow"))
                .willReturn(aResponse().withFixedDelay(6_000).withStatus(200)));
        DepartmentPushClient client = new DepartmentPushClient("outbound-key", urlPolicy);
        long start = System.nanoTime();

        assertFalse(client.push(institutionUrl("/slow"), Map.of("complaintId", 8)));

        long elapsedMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();
        assertTrue(elapsedMillis < 7_000, "request should be bounded by the configured timeout");
    }

    private DepartmentPushClient pushClient(CircuitBreaker breaker) {
        return new DepartmentPushClient(
                "outbound-key", urlPolicy, IntegrationRestClientFactory.create(), breaker);
    }

    private String institutionUrl(String path) {
        return "http://127.0.0.1:" + institution.port() + path;
    }
}
