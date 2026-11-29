package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/**
 * Wysyła (PUSH) zgłoszenie do zewnętrznego systemu urzędu na adres apiUrl wydziału.
 * Uwierzytelnia się kluczem wychodzącym (X-Api-Key) - osobnym od klucza przychodzącego.
 * Faza 2: przed każdym żądaniem adres przechodzi ścisłą walidację SSRF
 * (SsrfGuard: loopback/link-local/RFC1918/metadata + HTTPS-only w prod); jeżeli
 * wydział ma własne szyfrowane dane uwierzytelniające (AES-256-GCM w bazie),
 * używany jest ich sekret zamiast globalnego klucza.
 *
 * Scenariusz S7: klient ma twarde limity czasowe (connect 3 s / read 5 s), dzięki
 * czemu symulacja „Opóźnienie (>5s Timeout)" instytucji kończy się błędem timeout
 * w rejestrze dostarczeń, a aplikacja przechodzi na kanał awaryjny (e-mail).
 */
@Component
@Slf4j
public class DepartmentPushClient {

    private final RestClient http;
    private final String outboundKey;
    private final SsrfGuard ssrfGuard;

    public DepartmentPushClient(@Value("${integration.outbound-api-key:}") String outboundKey,
                                SsrfGuard ssrfGuard) {
        this.outboundKey = outboundKey;
        this.ssrfGuard = ssrfGuard;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    /** Wynik jednej próby wysyłki REST. */
    public record PushResult(boolean ok, int statusCode, String description, boolean timeout) {}

    /**
     * @return true jeśli wysłano poprawnie; false przy błędzie lub braku apiUrl.
     */
    public boolean push(String apiUrl, Map<String, Object> payload) {
        if (apiUrl == null || apiUrl.isBlank()) {
            return false; // wydział nie ma skonfigurowanego API -> pomijamy (zostaje email)
        }
        return pushCanonical(apiUrl, payload, null).ok();
    }

    /**
     * Wysyłka kanonicznego ładunku zgłoszenia (CanonicalComplaintPayload) z opcjonalnym
     * nagłówkiem Idempotency-Key (WF-87). Zwraca szczegółowy wynik próby (status HTTP,
     * opis błędu, flaga timeout) — zapisywany w rejestrze dostarczeń.
     */
    public PushResult pushCanonical(String apiUrl, Map<String, Object> payload, String idempotencyKey) {
        return pushCanonical(apiUrl, payload, idempotencyKey, null);
    }

    /**
     * Jak wyżej, z per-instytucyjnym sekretem (Faza 2): credential odszyfrowany
     * chwilowo z Department.outboundCredentialsEnc; null = globalny klucz wychodzący.
     */
    public PushResult pushCanonical(String apiUrl, Map<String, Object> payload, String idempotencyKey,
                                    String institutionCredential) {
        if (apiUrl == null || apiUrl.isBlank()) {
            return new PushResult(false, 0, "Brak apiUrl — pomijam wysyłkę REST", false);
        }
        // Faza 2: ścisła walidacja SSRF przed połączeniem (DNS rezolwowany).
        try {
            ssrfGuard.validate(apiUrl);
        } catch (SsrfGuard.SsrfBlockedException e) {
            log.error("PUSH: żądanie do {} zablokowane przez SSRF guard: {}", apiUrl, e.getMessage());
            return new PushResult(false, 0, "SSRF: " + e.getMessage(), false);
        }
        // Sekret per-instytucji ma pierwszeństwo; bez niego globalny klucz wychodzący.
        String apiKey = institutionCredential != null && !institutionCredential.isBlank()
                ? institutionCredential : outboundKey;
        try {
            var spec = http.post()
                    .uri(apiUrl)
                    .header("X-Api-Key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                spec = spec.header("Idempotency-Key", idempotencyKey);
            }
            var response = spec.retrieve().toBodilessEntity();
            log.info("PUSH: wysłano zgłoszenie #{} do {} (idempotencja: {}, uwierzytelnienie: {})",
                    payload.get("complaintId"), apiUrl, idempotencyKey,
                    institutionCredential != null ? "per-instytucja" : "globalny klucz");
            return new PushResult(true, response.getStatusCode().value(), "OK", false);
        } catch (org.springframework.web.client.ResourceAccessException e) {
            // Timeout połączenia/odczytu — tryb „Opóźnienie (>5s)" symulatora instytucji
            log.error("PUSH: timeout/błąd połączenia do {}: {}", apiUrl, e.getMessage());
            return new PushResult(false, 0, "Timeout: " + rootMessage(e), true);
        } catch (org.springframework.web.client.HttpStatusCodeException e) {
            log.error("PUSH: błąd HTTP {} od {}: {}", e.getStatusCode().value(), apiUrl, e.getResponseBodyAsString());
            return new PushResult(false, e.getStatusCode().value(),
                    "HTTP " + e.getStatusCode().value() + ": " + e.getResponseBodyAsString(), false);
        } catch (Exception e) {
            log.error("PUSH: błąd wysyłki do {}: {}", apiUrl, e.getMessage());
            return new PushResult(false, 0, rootMessage(e), false);
        }
    }

    private static String rootMessage(Throwable e) {
        String msg = e.getMessage();
        if (msg == null) return e.getClass().getSimpleName();
        return msg.length() > 400 ? msg.substring(0, 400) : msg;
    }
}
