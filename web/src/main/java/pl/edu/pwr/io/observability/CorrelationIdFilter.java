package pl.edu.pwr.io.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Filtr korelacji żądań (Faza 6): każdy HTTP-request dostaje traceId
 * (nagłówek X-Request-Id — zaakceptowany od reverse-proxy lub wygenerowany),
 * zapisywany w MDC jako traceId/correlationId. Wartość trafia do:
 *  - odpowiedzi (nagłówek X-Request-Id — korelacja klient–serwer–log),
 *  - każdego wpisu logu (logback-spring.xml: %X{traceId}, w prod polu MDC JSON).
 *
 * Filtr działa z najwyższym priorytetem (przed springSecurityFilterChain),
 * więc logi także z warstwy bezpieczeństwa niosą traceId.
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

    /** Nagłówek wejściowy/wyjściowy przenoszący identyfikator żądania. */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    /** Klucze MDC czytane przez logback-spring.xml. */
    public static final String MDC_TRACE_ID = "traceId";
    public static final String MDC_CORRELATION_ID = "correlationId";

    /** Ograniczenie długości przyjmowanego identyfikatora (ochrona przed nadużyciem nagłówka). */
    private static final int MAX_INCOMING_LENGTH = 128;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = sanitize(request.getHeader(REQUEST_ID_HEADER));
        if (traceId == null) {
            traceId = newTraceId();
        }
        MDC.put(MDC_TRACE_ID, traceId);
        MDC.put(MDC_CORRELATION_ID, traceId);
        response.setHeader(REQUEST_ID_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // Wątek z puli jest wielokrotnego użytku — MDC czyszczone obowiązkowo
            MDC.remove(MDC_TRACE_ID);
            MDC.remove(MDC_CORRELATION_ID);
        }
    }

    /** Akceptuje tylko bezpieczne znaki, odrzuca puste i zbyt długie wartości. */
    private static String sanitize(String incoming) {
        if (incoming == null || incoming.isBlank() || incoming.length() > MAX_INCOMING_LENGTH) {
            return null;
        }
        String trimmed = incoming.trim();
        return trimmed.matches("[A-Za-z0-9._\\-]+") ? trimmed : null;
    }

    /** Nowy identyfikator (UUID bez myślników — 32 znaki, przyjazny dla logów JSON). */
    static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
