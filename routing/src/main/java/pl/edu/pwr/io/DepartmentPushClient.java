package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;

import java.util.Map;

/**
 * Wysyła (PUSH) zgłoszenie do zewnętrznego systemu urzędu na adres apiUrl wydziału.
 * Uwierzytelnia się kluczem wychodzącym (X-Api-Key) - osobnym od klucza przychodzącego.
 */
@Component
@Slf4j
public class DepartmentPushClient {

    private final RestClient http;
    private final String outboundKey;
    private final OutboundUrlPolicy urlPolicy;
    private final CircuitBreaker circuitBreaker;

    public DepartmentPushClient(
            @Value("${integration.outbound-api-key:}") String outboundKey,
            OutboundUrlPolicy urlPolicy) {
        this(outboundKey, urlPolicy, IntegrationRestClientFactory.create(), CircuitBreaker.ofDefaults("departmentPush"));
    }

    DepartmentPushClient(
            String outboundKey,
            OutboundUrlPolicy urlPolicy,
            RestClient http,
            CircuitBreaker circuitBreaker) {
        this.outboundKey = outboundKey;
        this.urlPolicy = urlPolicy;
        this.http = http;
        this.circuitBreaker = circuitBreaker;
    }

    /**
     * @return true jeśli wysłano poprawnie; false przy błędzie lub braku apiUrl.
     */
    public boolean push(String apiUrl, Map<String, Object> payload) {
        if (apiUrl == null || apiUrl.isBlank()) {
            return false; // wydział nie ma skonfigurowanego API -> pomijamy (zostaje email)
        }
        try {
            urlPolicy.validate(apiUrl);
            Object complaintId = payload == null ? null : payload.get("complaintId");
            if (complaintId == null) {
                log.warn("PUSH rejected because the payload has no complaintId");
                return false;
            }
            return circuitBreaker.executeSupplier(() -> send(apiUrl, payload, complaintId));
        } catch (IllegalArgumentException e) {
            log.warn("PUSH rejected by outbound URL policy: {}", e.getMessage());
            return false;
        } catch (CallNotPermittedException e) {
            log.warn("PUSH circuit breaker is open for {}", uriHost(apiUrl));
            return false;
        } catch (RestClientException e) {
            log.error("PUSH failed for {}: {}", uriHost(apiUrl), e.getMessage());
            return false;
        }
    }

    private boolean send(String apiUrl, Map<String, Object> payload, Object complaintId) {
        Object rawAction = payload.get("action");
        String action = rawAction == null ? "CREATE" : rawAction.toString();
        http.post()
                .uri(apiUrl)
                .header("X-Api-Key", outboundKey)
                .header("Idempotency-Key", "complaint:" + complaintId + ":" + action)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
        log.info("PUSH delivered complaint #{}", complaintId);
        return true;
    }

    private static String uriHost(String value) {
        try {
            return java.net.URI.create(value).getHost();
        } catch (IllegalArgumentException e) {
            return "invalid-url";
        }
    }
}
