package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/**
 * Niskopoziomowy klient HTTP warstwy wychodzącej (Faza 5) — wspólna baza dla
 * odpornego pipeline'u dostarczeń, adaptera Open311, dostawcy tokena OAuth 2.0
 * i testera połączenia. Twarde limity czasowe (connect 3 s / read 5 s) jak w
 * DepartmentPushClient; wynik PRZENOSI wyjątki transportowe/HTTP na strukturę
 * wyniku, dzięki czemu pipeline klasyfikuje próbę (timeout / 5xx / 4xx / OK).
 *
 * Walidacja SSRF (SsrfGuard) należy do wywołującego — klient wykonuje wyłącznie
 * żądanie HTTP; pipeline waliduje adres przed każdą próbą ( też po Retry —
 * ochrona przed TOCTOU przy zmianie DNS).
 */
@Component
@Slf4j
public class OutboundHttpClient {

    /** Specyfikacja żądania wychodzącego. */
    public record RequestSpec(String method, String url, Map<String, String> headers,
                              String contentType, String body) {}

    /** Wynik pojedynczego żądania HTTP (bez wyjątków na 4xx/5xx). */
    public record Response(int statusCode, String body, boolean transportError, String errorMessage) {
        public static Response ok(int status, String body) {
            return new Response(status, body, false, null);
        }
        public static Response transport(String message) {
            return new Response(0, null, true, message);
        }
        public boolean successful() {
            return !transportError && statusCode >= 200 && statusCode < 300;
        }
    }

    private final RestClient http;

    public OutboundHttpClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * Wykonuje żądanie. Zwraca status + treść odpowiedzi; błąd transportowy
     * (timeout, brak połączenia, DNS) oznaczony transportError=true.
     */
    public Response exchange(RequestSpec spec) {
        try {
            var requestSpec = http.method(HttpMethod.valueOf(spec.method().toUpperCase()))
                    .uri(spec.url());
            if (spec.headers() != null) {
                for (var e : spec.headers().entrySet()) {
                    requestSpec = requestSpec.header(e.getKey(), e.getValue());
                }
            }
            if (spec.body() != null && !spec.body().isBlank()) {
                requestSpec = requestSpec.contentType(MediaType.parseMediaType(
                                spec.contentType() != null ? spec.contentType() : "application/json"))
                        .body(spec.body());
            }
            var response = requestSpec.exchange((clientRequest, clientResponse) -> {
                String body = clientResponse.getBody() != null
                        ? new String(clientResponse.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                        : null;
                return Response.ok(clientResponse.getStatusCode().value(),
                        body != null && body.length() > 8000 ? body.substring(0, 8000) : body);
            });
            log.debug("HTTP {} {} -> {}", spec.method(), spec.url(), response.statusCode());
            return response;
        } catch (ResourceAccessException e) {
            // Timeout połączenia/odczytu, brak trasy, DNS — klasyfikowane jako TIMEOUT/transport
            return Response.transport("Transport: " + rootMessage(e));
        } catch (HttpStatusCodeException e) {
            String body = e.getResponseBodyAsString();
            return new Response(e.getStatusCode().value(),
                    body != null && body.length() > 8000 ? body.substring(0, 8000) : body, false, null);
        } catch (Exception e) {
            return Response.transport(rootMessage(e));
        }
    }

    private static String rootMessage(Throwable e) {
        String msg = e.getMessage();
        if (msg == null) return e.getClass().getSimpleName();
        return msg.length() > 400 ? msg.substring(0, 400) : msg;
    }
}
