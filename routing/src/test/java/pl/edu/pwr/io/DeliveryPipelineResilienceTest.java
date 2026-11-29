package pl.edu.pwr.io;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;
import pl.edu.pwr.io.events.DeliveryEmailFallbackEvent;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testy odporności pipeline'u dostarczeń (Faza 5):
 *  - Retry: exponential backoff + jitter (ponawia transport/5xx, nie ponawia 4xx),
 *  - TimeLimiter: twarde 5 s → TIMEOUT,
 *  - CircuitBreaker PER-INSTYTUCJA: otwarcie izoluje JEDNĄ instytucję,
 *    pozostałe płyną dalej,
 *  - automatyczny fallback e-mail po wyczerpaniu prób,
 *  - klucz idempotencji (WF-87) niezmienny w delivery.
 */
@DisplayName("DeliveryPipeline — Resilience4j (CB per instytucja, Retry, TimeLimiter, fallback e-mail)")
class DeliveryPipelineResilienceTest {

    private InstitutionIntegrationRepository integrationRepository;
    private DeliveryRepository deliveryRepository;
    private DeliveryAttemptRepository attemptRepository;
    private OutboundHttpClient httpClient;
    private OAuthClientCredentialsTokenProvider oauthProvider;
    private ApplicationEventPublisher eventPublisher;

    private ExecutorService workerExecutor;
    private ScheduledExecutorService timeLimiterScheduler;

    private DeliveryPipeline pipeline;

    @BeforeEach
    void setUp() {
        integrationRepository = Mockito.mock(InstitutionIntegrationRepository.class);
        deliveryRepository = Mockito.mock(DeliveryRepository.class);
        attemptRepository = Mockito.mock(DeliveryAttemptRepository.class);
        httpClient = Mockito.mock(OutboundHttpClient.class);
        oauthProvider = Mockito.mock(OAuthClientCredentialsTokenProvider.class);
        eventPublisher = Mockito.mock(ApplicationEventPublisher.class);

        workerExecutor = Executors.newFixedThreadPool(4);
        timeLimiterScheduler = Executors.newSingleThreadScheduledExecutor();

        when(deliveryRepository.findByInstitutionCodeAndIdempotencyKey(any(), any()))
                .thenReturn(Optional.empty());
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));
        when(attemptRepository.save(any(DeliveryAttempt.class))).thenAnswer(i -> i.getArgument(0));

        pipeline = newPipeline(nonTrippingCircuitBreakerRegistry(), testRetryRegistry(),
                TimeLimiterRegistry.ofDefaults());
    }

    @AfterEach
    void tearDown() {
        workerExecutor.shutdownNow();
        timeLimiterScheduler.shutdownNow();
    }

    /* ===================== Konfiguracja testowa Resilience4j ===================== */

    /** Agresywny CB (min 2 wywołania, próg 50%) — otwiera obwód po 2 błędach (test CB). */
    private CircuitBreakerRegistry testCircuitBreakerRegistry() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(1)
                .recordExceptions(DeliveryPipeline.DeliveryTransportException.class)
                .ignoreExceptions(DeliveryPipeline.DeliveryNonRetryableException.class)
                .build();
        return CircuitBreakerRegistry.of(config);
    }

    /** CB bez otwierania obwodu — testy Retry/TimeLimiter bez wpływu CircuitBreaker. */
    private CircuitBreakerRegistry nonTrippingCircuitBreakerRegistry() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(100)
                .minimumNumberOfCalls(100)
                .failureRateThreshold(50)
                .recordExceptions(DeliveryPipeline.DeliveryTransportException.class)
                .ignoreExceptions(DeliveryPipeline.DeliveryNonRetryableException.class)
                .build();
        return CircuitBreakerRegistry.of(config);
    }

    private RetryRegistry testRetryRegistry() {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(3)
                // Baza 10 ms, mnożnik 2.0, jitter 0 (deterministyczny, szybki test)
                .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(10L, 2.0d, 0.0d))
                .retryOnException(e -> e instanceof DeliveryPipeline.DeliveryTransportException)
                .build();
        return RetryRegistry.of(config);
    }

    private DeliveryPipeline newPipeline(CircuitBreakerRegistry cbRegistry, RetryRegistry retryRegistry,
                                         TimeLimiterRegistry tlRegistry) {
        return new DeliveryPipeline(
                integrationRepository, deliveryRepository, attemptRepository,
                cbRegistry, retryRegistry, tlRegistry,
                timeLimiterScheduler, workerExecutor,
                httpClient, oauthProvider, new PayloadTemplateMapper(),
                new Open311Adapter(httpClient, new PayloadTemplateMapper()),
                Mockito.mock(InstitutionCredentialsCipher.class),
                new SsrfGuard(true, false), // dev: prywatne adresy dozwolone (symulator)
                eventPublisher);
    }

    private DeliveryPipeline pipelineWithProdSsrf() {
        return new DeliveryPipeline(
                integrationRepository, deliveryRepository, attemptRepository,
                testCircuitBreakerRegistry(), testRetryRegistry(), TimeLimiterRegistry.ofDefaults(),
                timeLimiterScheduler, workerExecutor,
                httpClient, oauthProvider, new PayloadTemplateMapper(),
                new Open311Adapter(httpClient, new PayloadTemplateMapper()),
                Mockito.mock(InstitutionCredentialsCipher.class),
                new SsrfGuard(false, false), // prod: prywatne adresy ZABLOKOWANE
                eventPublisher);
    }

    /* ===================== Komenda ===================== */

    private DeliveryPipeline.DeliveryCommand command(Long complaintId, String code, String apiUrl) {
        Map<String, Object> canonical = Map.of(
                "complaintId", complaintId,
                "idempotencyKey", "idem-complaint-" + complaintId + "-" + code.toLowerCase(),
                "title", "Zgłoszenie testowe",
                "description", "Opis testowy",
                "category", "roads");
        return new DeliveryPipeline.DeliveryCommand(null, complaintId, code,
                "Instytucja " + code, apiUrl, "urzednik@demo.pl", canonical,
                "[Zgłoszenie #" + complaintId + "] Zgłoszenie testowe",
                "treść e-mail", null, null);
    }

    /* ===================== Retry + sukces ===================== */

    @Test
    @DisplayName("Retry: dwie awarie 503 → trzecia próba 200 → DELIVERED, 3 rozliczone próby")
    void succeedsAfterRetries() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class)))
                .thenReturn(new OutboundHttpClient.Response(503, "unavailable", false, null))
                .thenReturn(new OutboundHttpClient.Response(503, "unavailable", false, null))
                .thenReturn(OutboundHttpClient.Response.ok(200, "{}"));

        DeliveryPipeline.DeliveryExecution result =
                pipeline.deliver(command(1L, "ZZM", "http://localhost:8099/inbox"));

        assertEquals("DELIVERED", result.status());
        assertEquals(3, result.attempts());
        assertEquals("idem-complaint-1-zzm", result.idempotencyKey());
        verify(httpClient, times(3)).exchange(any(OutboundHttpClient.RequestSpec.class));

        ArgumentCaptor<DeliveryAttempt> attempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, times(3)).save(attempts.capture());
        List<String> outcomes = attempts.getAllValues().stream().map(DeliveryAttempt::getOutcome).toList();
        assertEquals(List.of("FAILED", "FAILED", "SUCCESS"), outcomes);

        ArgumentCaptor<Delivery> deliveries = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository, atLeast(2)).save(deliveries.capture());
        assertEquals("idem-complaint-1-zzm", deliveries.getValue().getIdempotencyKey());
    }

    @Test
    @DisplayName("Wyczerpanie prób (3×503) → AUTOMATYCZNY FALLBACK e-mail + zdarzenie")
    void fallsBackToEmailAfterExhaustedRetries() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(503, "unavailable", false, null));

        DeliveryPipeline.DeliveryExecution result =
                pipeline.deliver(command(2L, "MPWIK", "http://localhost:8099/inbox"));

        assertEquals("FALLBACK_EMAIL", result.status());
        assertTrue(result.message().contains("e-mail"));
        verify(httpClient, times(3)).exchange(any(OutboundHttpClient.RequestSpec.class));

        ArgumentCaptor<DeliveryAttempt> attempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, times(4)).save(attempts.capture());
        List<String> outcomes = attempts.getAllValues().stream().map(DeliveryAttempt::getOutcome).toList();
        assertEquals(List.of("FAILED", "FAILED", "FAILED", "FALLBACK_EMAIL"), outcomes);

        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(1)).publishEvent(events.capture());
        DeliveryEmailFallbackEvent event = (DeliveryEmailFallbackEvent) events.getValue();
        assertEquals(2L, event.complaintId());
        assertEquals("urzednik@demo.pl", event.email());
    }

    @Test
    @DisplayName("TimeLimiter: odpowiedź dłużej niż limit → próby TIMEOUT, potem fallback e-mail")
    void timeLimiterProducesTimeoutAttempts() {
        // CB z wysokim progiem — testujemy WYŁĄCZNIE TimeLimiter (bez otwarcia obwodu)
        CircuitBreakerConfig noTrip = CircuitBreakerConfig.custom()
                .slidingWindowSize(100)
                .minimumNumberOfCalls(100)
                .failureRateThreshold(50)
                .recordExceptions(DeliveryPipeline.DeliveryTransportException.class)
                .ignoreExceptions(DeliveryPipeline.DeliveryNonRetryableException.class)
                .build();
        DeliveryPipeline shortLimiterPipeline = newPipeline(CircuitBreakerRegistry.of(noTrip),
                testRetryRegistry(),
                TimeLimiterRegistry.of(TimeLimiterConfig.custom()
                        .timeoutDuration(Duration.ofMillis(120))
                        .cancelRunningFuture(true)
                        .build()));
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenAnswer(i -> {
            Thread.sleep(400); // dłużej niż limit TimeLimiter (120 ms)
            return OutboundHttpClient.Response.ok(200, "{}");
        });

        DeliveryPipeline.DeliveryExecution result =
                shortLimiterPipeline.deliver(command(3L, "ZZM", "http://localhost:8099/inbox"));

        assertEquals("FALLBACK_EMAIL", result.status());
        ArgumentCaptor<DeliveryAttempt> attempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, times(4)).save(attempts.capture());
        for (int i = 0; i < 3; i++) {
            assertEquals("TIMEOUT", attempts.getAllValues().get(i).getOutcome());
        }
    }

    @Test
    @DisplayName("4xx nie podlega Retry: jedna próba, fallback e-mail, obwód nietknięty")
    void clientErrorFailsFastWithoutRetry() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(401, "{\"error\":\"bad key\"}", false, null));

        DeliveryPipeline.DeliveryExecution result =
                pipeline.deliver(command(4L, "ZZM", "http://localhost:8099/inbox"));

        assertEquals("FALLBACK_EMAIL", result.status());
        verify(httpClient, times(1)).exchange(any(OutboundHttpClient.RequestSpec.class));
        ArgumentCaptor<DeliveryAttempt> attempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, times(2)).save(attempts.capture());
        assertEquals("FAILED", attempts.getAllValues().get(0).getOutcome());
        assertEquals(401, attempts.getAllValues().get(0).getStatusCode());
    }

    /* ===================== CircuitBreaker per-instytucja ===================== */

    @Test
    @DisplayName("CircuitBreaker: otwarcie obwodu ZZM → CIRCUIT_OPEN fast-fail, MPWIK działa dalej")
    void circuitBreakerIsolatesInstitution() {
        // Wydzielony pipeline z agresywnym CB (min 2 wywołania, próg 50%)
        DeliveryPipeline trippingPipeline = newPipeline(testCircuitBreakerRegistry(), testRetryRegistry(),
                TimeLimiterRegistry.ofDefaults());
        // 1. Pierwsze dostarczenie do ZZM: 2 nieudane wywołania → obwód ZZM OPEN w trakcie dostarczenia
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(503, "unavailable", false, null));
        pipeline = trippingPipeline;
        pipeline.deliver(command(10L, "ZZM", "http://localhost:8099/inbox"));

        // 2. Trzecie dostarczenie do ZZM: natychmiastowe CIRCUIT_OPEN, ZERO wywołań HTTP
        int callsBefore = Mockito.mockingDetails(httpClient).getInvocations().size();
        DeliveryPipeline.DeliveryExecution blocked =
                pipeline.deliver(command(12L, "ZZM", "http://localhost:8099/inbox"));
        assertEquals("FALLBACK_EMAIL", blocked.status());
        ArgumentCaptor<DeliveryAttempt> blockedAttempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, Mockito.atLeastOnce()).save(blockedAttempts.capture());
        assertTrue(blockedAttempts.getAllValues().stream()
                .anyMatch(a -> "CIRCUIT_OPEN".equals(a.getOutcome())),
                () -> "outcomes=" + blockedAttempts.getAllValues().stream()
                        .map(DeliveryAttempt::getOutcome).toList());
        int callsAfterZzmBlocked = Mockito.mockingDetails(httpClient).getInvocations().size();
        assertEquals(callsBefore, callsAfterZzmBlocked); // fast-fail: brak HTTP

        // 3. IZOLACJA: MPWIK działa normalnie, mimo że ZZM ma otwarty obwód
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200, "{}"));
        int callsBeforeMpwik = Mockito.mockingDetails(httpClient).getInvocations().size();
        DeliveryPipeline.DeliveryExecution other =
                pipeline.deliver(command(13L, "MPWIK", "http://localhost:8099/inbox"));
        assertEquals("DELIVERED", other.status());
        assertEquals(callsBeforeMpwik + 1,
                Mockito.mockingDetails(httpClient).getInvocations().size()); // 1 wywołanie HTTP
    }

    /* ===================== SSRF ===================== */

    @Test
    @DisplayName("SSRF prod-guard: apiUrl na loopback → blokada bez HTTP, fallback e-mail")
    void ssrfBlockedTargetSkipsHttp() {
        DeliveryPipeline guarded = pipelineWithProdSsrf();
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200, "{}"));

        DeliveryPipeline.DeliveryExecution result =
                guarded.deliver(command(20L, "ZZM", "http://127.0.0.1:8099/inbox"));

        assertEquals("FALLBACK_EMAIL", result.status());
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
        ArgumentCaptor<DeliveryAttempt> attempts = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository, times(2)).save(attempts.capture());
        assertTrue(attempts.getAllValues().get(0).getDetail().contains("SSRF"));
    }

    /* ===================== Kanał e-mail i Open311 ===================== */

    @Test
    @DisplayName("Adapter EMAIL (konfiguracja instytucji): doręczenie lokalne, bez HTTP, bez zdarzenia")
    void emailChannelDeliveredLocally() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("EMAIL");
        cfg.setAuthType("NONE");
        cfg.setPayloadFormat("JSON");
        when(integrationRepository.findByDepartmentId(any())).thenReturn(Optional.of(cfg));

        DeliveryPipeline.DeliveryExecution result =
                pipeline.deliver(command(30L, "EKOSYSTEM", null));

        assertEquals("DELIVERED", result.status());
        assertEquals("EMAIL", result.channel());
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Adapter OPEN311: service_request_id z odpowiedzi trafia do delivery.externalRef")
    void open311CreateStoresExternalRef() {
        InstitutionIntegration cfg = new InstitutionIntegration();
        cfg.setDepartmentId(1L);
        cfg.setAdapterType("OPEN311");
        cfg.setAuthType("API_KEY");
        cfg.setPayloadFormat("JSON");
        when(integrationRepository.findByDepartmentId(any())).thenReturn(Optional.of(cfg));
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200, "[{\"service_request_id\":\"SR-77\",\"status\":\"open\"}]"));

        Map<String, Object> canonical = Map.of(
                "complaintId", 40L,
                "idempotencyKey", "idem-complaint-40-wro-311",
                "title", "Uszkodzone znaki",
                "description", "Znak ograniczenia prędkości wywrócony",
                "category", "transport",
                "latitude", 51.11,
                "longitude", 17.02,
                "address", "ul. Ostatnia 3",
                "routedAt", "2026-11-20T12:00:00");
        DeliveryPipeline.DeliveryCommand cmd = new DeliveryPipeline.DeliveryCommand(
                1L, 40L, "WRO-311", "Wrocław Geoportal 311 (Open311)",
                "http://localhost:8099/georeport/v2", "geoportal@demo.pl", canonical,
                "[Zgłoszenie #40]", "treść", null, null);

        DeliveryPipeline.DeliveryExecution result = pipeline.deliver(cmd);

        assertEquals("DELIVERED", result.status());
        assertEquals("OPEN311", result.channel());
        assertEquals("SR-77", result.externalRef());
        assertNotNull(result.idempotencyKey());

        ArgumentCaptor<OutboundHttpClient.RequestSpec> specs =
                ArgumentCaptor.forClass(OutboundHttpClient.RequestSpec.class);
        verify(httpClient, times(1)).exchange(specs.capture());
        assertTrue(specs.getValue().body().contains("transport"));
        assertTrue(specs.getValue().body().contains("idem-complaint-40-wro-311"));
    }

    /* ===================== Doręczenie lokalne (PULL) ===================== */

    @Test
    @DisplayName("Kanał PULL: doręczenie lokalne DELIVERED z kluczem idempotencji")
    void localPullDelivery() {
        DeliveryPipeline.DeliveryExecution result =
                pipeline.recordLocalDelivery(command(50L, "ZDIUM", null), "Gotowe do pobrania");

        assertEquals("DELIVERED", result.status());
        assertEquals("REST_PULL", result.channel());
        assertEquals("idem-complaint-50-zdium", result.idempotencyKey());
        verify(httpClient, never()).exchange(any(OutboundHttpClient.RequestSpec.class));
        verify(eventPublisher, never()).publishEvent(any());
    }
}
