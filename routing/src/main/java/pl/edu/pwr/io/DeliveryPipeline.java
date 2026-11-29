package pl.edu.pwr.io;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.DeliveryEmailFallbackEvent;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Odporny pipeline dostarczeń zgłoszeń do systemów zewnętrznych instytucji (Faza 5).
 *
 * Resilience4j:
 *  - CircuitBreaker PER-INSTYTUCJA („inst-" + kod): niedostępność jednej instytucji
 *    (awaria/timeout/5xx) otwiera WYŁĄCZNIE jej obwód — dostarczenia pozostałych
 *    instytucji płyną dalej; próby do instytucji z otwartym obwodem kończą się
 *    natychmiast (CIRCUIT_OPEN) i przechodzą na kanał awaryjny e-mail (fast-fail).
 *  - Retry: exponential backoff + jitter (konfig. DeliveryResilienceConfig); ponawia
 *    wyłącznie błędy dostępności (timeout/transport/5xx/429); 4xx i błędy
 *    konfiguracji nie podlegają ponowieniu i nie otwierają obwodu.
 *  - TimeLimiter: twarde 5 s na próbę (cancelRunningFuture) — scenariusz S7
 *    „Opóźnienie (>5 s)" klasyfikowane jako TIMEOUT.
 *
 * Gwarancja doręczenia: po wyczerpaniu prób (lub otwarciu obwodu, lub błędzie
 * niepodlegającym ponowieniu) — AUTOMATYCZNY FALLBACK na kanał e-mail (attempt
 * FALLBACK_EMAIL, status FALLBACK_EMAIL, zdarzenie DeliveryEmailFallbackEvent
 * → wysyłka przez EmailSender). Klucz idempotencji (WF-87) pozostaje niezmienny
 * między próbami — instytucja deduplikuje ponowną wysyłkę bez duplikatu sprawy.
 *
 * Każda próba rozliczana jest w delivery_attempt: SUCCESS / FAILED / TIMEOUT /
 * CIRCUIT_OPEN / FALLBACK_EMAIL + kod HTTP, czas trwania i szczegóły błędu.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeliveryPipeline {

    /* ===================== Wyjątki klasyfikujące ===================== */

    /** Błąd dostępności — podlega Retry i liczy się do CircuitBreaker. */
    public static class DeliveryTransportException extends RuntimeException {
        public DeliveryTransportException(String message) {
            super(message);
        }
    }

    /** Błąd konfiguracji/klienta (4xx, SSRF, brak apiUrl) — bez Retry, nie liczy się do CB. */
    public static class DeliveryNonRetryableException extends RuntimeException {
        public DeliveryNonRetryableException(String message) {
            super(message);
        }
    }

    /* ===================== Komenda i wynik ===================== */

    public record DeliveryCommand(
            Long departmentId,
            Long complaintId,
            String institutionCode,
            String institutionName,
            String apiUrl,
            String institutionEmail,
            Map<String, Object> canonicalPayload,
            String emailSubject,
            String emailBody,
            String integrationCredentialsEnc,
            String legacyCredentialsEnc) {}

    public record DeliveryExecution(
            Long deliveryId,
            String channel,
            String adapter,
            String status,
            int attempts,
            String lastError,
            String externalRef,
            String idempotencyKey,
            String message) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private final InstitutionIntegrationRepository integrationRepository;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;
    private final TimeLimiterRegistry timeLimiterRegistry;
    private final ScheduledExecutorService timeLimiterScheduler;
    private final ExecutorService workerExecutor;
    private final OutboundHttpClient httpClient;
    private final OAuthClientCredentialsTokenProvider oauthProvider;
    private final PayloadTemplateMapper templateMapper;
    private final Open311Adapter open311Adapter;
    private final InstitutionCredentialsCipher credentialsCipher;
    private final SsrfGuard ssrfGuard;
    private final ApplicationEventPublisher eventPublisher;

    /* ===================== API publiczne ===================== */

    /** Odpowiednie doręczenie zgłoszenia do instytucji (adapter wg konfiguracji). */
    public DeliveryExecution deliver(DeliveryCommand cmd) {
        String code = normalizeCode(cmd.institutionCode());
        String idempotencyKey = resolveIdempotencyKey(cmd, code);
        InstitutionIntegration cfg = loadIntegration(cmd.departmentId());
        String adapterType = resolveAdapterType(cfg, cmd);
        String channel = "OPEN311".equals(adapterType) ? "OPEN311" : "REST_PUSH";

        Delivery delivery = upsertDelivery(cmd, code, idempotencyKey, channel, adapterType);
        log.info("Pipeline dostarczeń: zgłoszenie #{} → '{}' (adapter={}, idem={})",
                cmd.complaintId(), cmd.institutionName(), adapterType, idempotencyKey);

        if ("EMAIL".equals(adapterType)) {
            return emailDelivery(delivery, cmd, false, "E-mail kanałem podstawowym (konfiguracja instytucji)");
        }
        try {
            return resilientRestDelivery(delivery, cmd, cfg, adapterType);
        } catch (DeliveryPipelineException e) {
            return emailDelivery(delivery, cmd, true, e.getMessage());
        } catch (Exception e) {
            log.error("Pipeline dostarczeń: błąd krytyczny dostarczenia #{} → {}: {}",
                    cmd.complaintId(), cmd.institutionName(), e.getMessage(), e);
            return emailDelivery(delivery, cmd, true, "Błąd pipeline'u: " + rootMessage(e));
        }
    }

    /** Doręczenie lokalne (kanał PULL — urząd sam pobiera zgłoszenie z naszego API). */
    public DeliveryExecution recordLocalDelivery(DeliveryCommand cmd, String message) {
        String code = normalizeCode(cmd.institutionCode());
        String idempotencyKey = resolveIdempotencyKey(cmd, code);
        Delivery delivery = upsertDelivery(cmd, code, idempotencyKey, "REST_PULL", "REST_PULL");
        delivery.setStatus("DELIVERED");
        delivery.setAttempts(1);
        delivery.setLastError(null);
        save(delivery);
        recordAttempt(delivery, 1, "SUCCESS", null, message != null ? message : "Doręczenie lokalne (PULL)", 0);
        return toExecution(delivery, message != null ? message : "Zgłoszenie gotowe do pobrania (REST PULL)");
    }

    /** Wyjątek wewnętrzny: terminalne niepowodzenie REST z gotowym opisem. */
    private static class DeliveryPipelineException extends RuntimeException {
        public DeliveryPipelineException(String message) {
            super(message);
        }
    }

    /* ===================== Resilient REST / Open311 ===================== */

    private DeliveryExecution resilientRestDelivery(Delivery delivery, DeliveryCommand cmd,
                                                    InstitutionIntegration cfg, String adapterType) {
        String code = delivery.getInstitutionCode();
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker("inst-" + code);
        Retry retry = retryRegistry.retry("inst-" + code);
        TimeLimiter timeLimiter = timeLimiterRegistry.timeLimiter("inst-" + code);

        if (cmd.apiUrl() == null || cmd.apiUrl().isBlank()) {
            throw new DeliveryPipelineException("Instytucja nie ma skonfigurowanego adresu apiUrl");
        }

        String secret = resolveSecret(cfg, cmd);
        boolean oauth = cfg != null && "OAUTH_CC".equals(cfg.getAuthType());
        String bearerToken = oauth ? oauthProvider.getAccessToken(
                cfg.getTokenUrl(), cfg.getClientId(), secret, cfg.getScope()) : null;
        String apiKey = oauth ? null : secret;

        boolean xml = cfg != null && "XML".equalsIgnoreCase(cfg.getPayloadFormat());
        String contentType = xml ? "application/xml" : "application/json";
        String body = "OPEN311".equals(adapterType)
                ? null // ładunek buduje adapter w performHttpCall
                : renderBody(cfg, cmd.canonicalPayload(), xml ? "XML" : "JSON");
        Map<String, Object> open311Fields = "OPEN311".equals(adapterType)
                ? open311Adapter.buildServiceRequestFields(cmd.canonicalPayload(), apiKey)
                : null;

        AtomicInteger attemptNo = new AtomicInteger();
        String errorMessage;

        try {
            // Retry (exponential backoff + jitter) OTACZA CircuitBreaker → TimeLimiter → HTTP.
            // Każde wywołanie suppliera = jedna rozliczona próba (delivery_attempt).
            Retry.decorateSupplier(retry, () -> executeAttempt(
                            delivery, cmd, circuitBreaker, timeLimiter, attemptNo,
                            adapterType, contentType, body, open311Fields, apiKey, bearerToken))
                    .get();
            return finishSuccess(delivery, attemptNo.get());
        } catch (CallNotPermittedException e) {
            recordAttempt(delivery, attemptNo.incrementAndGet(), "CIRCUIT_OPEN", null,
                    "CircuitBreaker instytucji " + code + " OPEN — próba pominięta (fast-fail)", 0);
            errorMessage = "CircuitBreaker OPEN (niedostępność instytucji " + code + ")";
        } catch (DeliveryNonRetryableException e) {
            errorMessage = "Błąd niepodlegający ponowieniu: " + rootMessage(e);
        } catch (Exception e) {
            errorMessage = "Wyczerpano próby (Retry): " + rootMessage(unwrap(e));
        }

        delivery.setAttempts(attemptNo.get());
        delivery.setLastError(errorMessage);
        log.warn("Dostarczenie zgłoszenia #{} do '{}' nieudane po {} próbach: {} — AUTOMATYCZNY FALLBACK na e-mail",
                cmd.complaintId(), cmd.institutionName(), delivery.getAttempts(), errorMessage);
        return emailDelivery(delivery, cmd, true, errorMessage);
    }

    /** Jedna próba: SSRF → CircuitBreaker(→ TimeLimiter → HTTP → klasyfikacja) → delivery_attempt. */
    private String executeAttempt(Delivery delivery, DeliveryCommand cmd, CircuitBreaker circuitBreaker,
                                  TimeLimiter timeLimiter, AtomicInteger attemptNo,
                                  String adapterType, String contentType, String body,
                                  Map<String, Object> open311Fields, String apiKey, String bearerToken) {
        int no = attemptNo.incrementAndGet();
        long start = System.currentTimeMillis();

        // 1. SSRF guard przed KAŻDĄ próbą (Retry może ponowić po zmianie DNS — TOCTOU);
        //    poza obwodem CB — błąd konfiguracji nie powinien otwierać obwodu instytucji.
        SsrfGuard.Verdict verdict = ssrfVerdict(cmd.apiUrl());
        if (!verdict.allowed()) {
            recordAttempt(delivery, no, "FAILED", null, "SSRF: " + verdict.reason(), elapsed(start));
            throw new DeliveryNonRetryableException("SSRF: " + verdict.reason());
        }

        // 2. CircuitBreaker per instytucja otacza TimeLimiter (5 s), HTTP i KLASYFIKACJĘ —
        //    błędy transportowe i 5xx liczą się do progu otwarcia obwodu instytucji.
        try {
            return circuitBreaker.executeSupplier(() -> {
                OutboundHttpClient.Response response;
                try {
                    response = timeLimited(timeLimiter, () -> performHttpCall(adapterType, cmd,
                            contentType, body, open311Fields, apiKey, bearerToken));
                } catch (DeliveryTransportException dte) {
                    // Timeout TimeLimiter / anulowane zadanie — rozliczenie próby w obwodzie
                    recordAttempt(delivery, no, "TIMEOUT", null, dte.getMessage(), elapsed(start));
                    throw dte;
                }
                return classifyResponse(response, delivery, no, start, adapterType, contentType);
            });
        } catch (RuntimeException e) {
            Throwable cause = unwrap(e);
            if (cause instanceof CallNotPermittedException cnp) {
                throw cnp;
            }
            if (cause instanceof DeliveryTransportException dte) {
                throw dte; // próba już rozliczona wewnątrz obwodu
            }
            if (cause instanceof DeliveryNonRetryableException nre) {
                throw nre; // próba już rozliczona wewnątrz obwodu
            }
            recordAttempt(delivery, no, "FAILED", null, rootMessage(cause), elapsed(start));
            throw new DeliveryTransportException(rootMessage(cause));
        }
    }

    /** Klasyfikacja odpowiedzi (wewnątrz obwodu CB): SUCCESS / TIMEOUT / FAILED + delivery_attempt. */
    private String classifyResponse(OutboundHttpClient.Response response, Delivery delivery,
                                    int no, long start, String adapterType, String contentType) {
        long duration = elapsed(start);
        if (response.successful()) {
            String detail = "HTTP " + response.statusCode();
            if ("OPEN311".equals(adapterType)) {
                String requestId = parseOpen311ServiceRequestId(response.body(), contentType);
                if (requestId == null) {
                    recordAttempt(delivery, no, "FAILED", response.statusCode(),
                            "Odpowiedź 2xx bez service_request_id", duration);
                    throw new DeliveryTransportException("Open311: odpowiedź 2xx bez service_request_id");
                }
                delivery.setExternalRef(requestId);
                detail = "HTTP " + response.statusCode() + ", service_request_id=" + requestId;
            }
            recordAttempt(delivery, no, "SUCCESS", response.statusCode(), detail, duration);
            delivery.setLastError(null);
            return "OK";
        }
        if (response.transportError()) {
            // Timeout/brak połączenia/DNS — próba transportowa (TimeLimiter 5 s, chaos S7)
            recordAttempt(delivery, no, "TIMEOUT", null, response.errorMessage(), duration);
            throw new DeliveryTransportException(response.errorMessage());
        }
        if (response.statusCode() >= 500 || response.statusCode() == 429 || response.statusCode() == 408) {
            // Błąd po stronie instytucji — retryable i liczy się do progu CB
            String detail = "HTTP " + response.statusCode() + ": " + snippet(response.body());
            recordAttempt(delivery, no, "FAILED", response.statusCode(), detail, duration);
            throw new DeliveryTransportException("HTTP " + response.statusCode());
        }
        recordAttempt(delivery, no, "FAILED", response.statusCode(),
                "HTTP " + response.statusCode() + ": " + snippet(response.body()), duration);
        throw new DeliveryNonRetryableException("HTTP " + response.statusCode() + " od instytucji");
    }

    /** Wywołanie HTTP odpowiedniego adaptera (REST kanoniczny / szablon / Open311). */
    private OutboundHttpClient.Response performHttpCall(String adapterType, DeliveryCommand cmd,
                                                        String contentType, String body,
                                                        Map<String, Object> open311Fields,
                                                        String apiKey, String bearerToken) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (bearerToken != null) {
            headers.put("Authorization", "Bearer " + bearerToken);
        } else if (apiKey != null && !apiKey.isBlank()) {
            headers.put("X-Api-Key", apiKey);
        }
        if ("OPEN311".equals(adapterType)) {
            boolean xml = "application/xml".equals(contentType);
            String payload = xml ? templateMapper.toXml(open311Fields, "service_request")
                    : templateMapper.toJson(open311Fields);
            return httpClient.exchange(new OutboundHttpClient.RequestSpec(
                    "POST", cmd.apiUrl(), headers, contentType, payload));
        }
        headers.put("Idempotency-Key", String.valueOf(cmd.canonicalPayload().get("idempotencyKey")));
        return httpClient.exchange(new OutboundHttpClient.RequestSpec(
                "POST", cmd.apiUrl(), headers, contentType, body));
    }

    /** TimeLimiter: twarde 5 s na próbę; przekroczenie → DeliveryTransportException (retryable). */
    private OutboundHttpClient.Response timeLimited(TimeLimiter timeLimiter,
                                                    java.util.function.Supplier<OutboundHttpClient.Response> call) {
        try {
            return timeLimiter.executeCompletionStage(timeLimiterScheduler,
                            () -> CompletableFuture.supplyAsync(call, workerExecutor))
                    .toCompletableFuture().join();
        } catch (CompletionException e) {
            Throwable cause = unwrap(e);
            if (cause instanceof TimeoutException) {
                throw new DeliveryTransportException("TimeLimiter: przekroczono limit 5 s");
            }
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new DeliveryTransportException(rootMessage(cause));
        }
    }

    /* ===================== Kanał e-mail (podstawowy + awaryjny) ===================== */

    private DeliveryExecution emailDelivery(Delivery delivery, DeliveryCommand cmd,
                                            boolean fallback, String reason) {
        recordAttempt(delivery, delivery.getAttempts() + 1, fallback ? "FALLBACK_EMAIL" : "SUCCESS",
                null, fallback ? "Fallback e-mail: " + reason : reason, 0);
        delivery.setStatus(fallback ? "FALLBACK_EMAIL" : "DELIVERED");
        delivery.setLastError(fallback ? reason : null);
        delivery.setChannel("EMAIL");
        delivery.setAdapter("EMAIL");
        save(delivery);

        if (fallback) {
            eventPublisher.publishEvent(new DeliveryEmailFallbackEvent(
                    cmd.complaintId(), delivery.getInstitutionCode(), cmd.institutionName(),
                    cmd.institutionEmail(), cmd.emailSubject(), cmd.emailBody(), reason));
            log.info("Fallback e-mail dla zgłoszenia #{} → '{}' ({})",
                    cmd.complaintId(), cmd.institutionName(), cmd.institutionEmail());
        }
        return toExecution(delivery, fallback
                ? "FAILED — " + reason + " — automatyczny kanał awaryjny e-mail"
                : reason);
    }

    /* ===================== Pomocnicze ===================== */

    private String renderBody(InstitutionIntegration cfg, Map<String, Object> canonical, String format) {
        if (cfg != null && cfg.getMappingTemplate() != null && !cfg.getMappingTemplate().isBlank()) {
            return templateMapper.render(format, cfg.getMappingTemplate(), canonical).body();
        }
        return templateMapper.toJson(canonical);
    }

    private SsrfGuard.Verdict ssrfVerdict(String apiUrl) {
        try {
            ssrfGuard.validate(apiUrl);
            return new SsrfGuard.Verdict(true, null);
        } catch (SsrfGuard.SsrfBlockedException e) {
            return new SsrfGuard.Verdict(false, e.getMessage());
        }
    }

    private Delivery upsertDelivery(DeliveryCommand cmd, String code, String idempotencyKey,
                                    String channel, String adapterType) {
        Delivery delivery = deliveryRepository
                .findByInstitutionCodeAndIdempotencyKey(code, idempotencyKey)
                .orElseGet(Delivery::new);
        if (delivery.getId() == null) {
            delivery.setComplaintId(cmd.complaintId());
            delivery.setInstitutionCode(code);
            delivery.setInstitutionName(cmd.institutionName());
            delivery.setChannel(channel);
            delivery.setAdapter(adapterType);
            delivery.setIdempotencyKey(idempotencyKey);
            delivery.setStatus("PENDING");
            delivery.setCreatedAt(LocalDateTime.now());
        }
        save(delivery);
        return delivery;
    }

    private void recordAttempt(Delivery delivery, int attemptNo, String outcome,
                               Integer statusCode, String detail, long durationMs) {
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setDeliveryId(delivery.getId());
        attempt.setAttemptNo(attemptNo);
        attempt.setOutcome(outcome);
        attempt.setStatusCode(statusCode);
        attempt.setDetail(detail != null && detail.length() > 500 ? detail.substring(0, 500) : detail);
        attempt.setDurationMs(durationMs);
        attempt.setAttemptedAt(LocalDateTime.now());
        attemptRepository.save(attempt);
    }

    private void save(Delivery delivery) {
        delivery.setUpdatedAt(LocalDateTime.now());
        deliveryRepository.save(delivery);
    }

    private DeliveryExecution finishSuccess(Delivery delivery, int attempts) {
        delivery.setAttempts(attempts);
        delivery.setStatus("DELIVERED");
        save(delivery);
        return toExecution(delivery, "Dostarczono (adapter " + delivery.getAdapter()
                + ", prób: " + attempts + ")");
    }

    /** service_request_id z odpowiedzi instytucji Open311 (JSON: tablica/obiekt; XML: element). */
    private String parseOpen311ServiceRequestId(String body, String contentType) {
        String id;
        if ("application/xml".equals(contentType)) {
            id = templateMapper.extractXmlElement(body, "service_request_id");
        } else {
            try {
                JsonNode node = JSON.readTree(body == null ? "{}" : body);
                JsonNode first = node.isArray() && node.size() > 0 ? node.get(0) : node;
                id = first.path("service_request_id").asText(null);
            } catch (Exception e) {
                id = null;
            }
        }
        return (id == null || id.isBlank()) ? null : id;
    }

    private InstitutionIntegration loadIntegration(Long departmentId) {
        return departmentId == null ? null
                : integrationRepository.findByDepartmentId(departmentId).orElse(null);
    }

    private String resolveAdapterType(InstitutionIntegration cfg, DeliveryCommand cmd) {
        if (cfg != null && cfg.getAdapterType() != null && !cfg.getAdapterType().isBlank()) {
            return cfg.getAdapterType();
        }
        return (cmd.apiUrl() != null && !cmd.apiUrl().isBlank()) ? "REST_PUSH" : "EMAIL";
    }

    /** Rozszyfrowanie sekretu: konfiguracja integracji (apiKey/clientSecret) lub legacy V26. */
    private String resolveSecret(InstitutionIntegration cfg, DeliveryCommand cmd) {
        String enc = cfg != null ? cfg.getCredentialsEnc() : null;
        if (enc == null || enc.isBlank()) {
            enc = cmd.legacyCredentialsEnc();
        }
        if (enc == null || enc.isBlank()) {
            return null;
        }
        try {
            String json = credentialsCipher.decrypt(enc);
            JsonNode node = JSON.readTree(json);
            boolean oauth = cfg != null && "OAUTH_CC".equals(cfg.getAuthType());
            String secret = oauth ? node.path("clientSecret").asText(null)
                    : node.path("apiKey").asText(null);
            if (secret != null && !secret.isBlank()) {
                return secret;
            }
            // Legacy: wartość jako tekst bez struktury JSON
            return json;
        } catch (Exception e) {
            log.error("Nie udało się odszyfrować sekretu instytucji '{}': {}",
                    cmd.institutionName(), e.getMessage());
            return null;
        }
    }

    private static String resolveIdempotencyKey(DeliveryCommand cmd, String code) {
        Object key = cmd.canonicalPayload().get("idempotencyKey");
        if (key != null && !String.valueOf(key).isBlank()) {
            return String.valueOf(key);
        }
        return InstitutionChannels.idempotencyKey(cmd.complaintId(), code.toLowerCase());
    }

    private static String normalizeCode(String code) {
        return (code == null ? "" : code.trim()).toUpperCase();
    }

    private static Throwable unwrap(Throwable e) {
        return e.getCause() != null ? e.getCause() : e;
    }

    private static long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }

    private static String snippet(String body) {
        if (body == null) return "(brak treści)";
        return body.length() > 300 ? body.substring(0, 300) : body;
    }

    private static String rootMessage(Throwable e) {
        String msg = e.getMessage();
        return msg == null ? e.getClass().getSimpleName()
                : (msg.length() > 400 ? msg.substring(0, 400) : msg);
    }

    private static DeliveryExecution toExecution(Delivery d, String message) {
        return new DeliveryExecution(d.getId(), d.getChannel(), d.getAdapter(), d.getStatus(),
                d.getAttempts(), d.getLastError(), d.getExternalRef(), d.getIdempotencyKey(), message);
    }
}
