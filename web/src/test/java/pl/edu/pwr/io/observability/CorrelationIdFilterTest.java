package pl.edu.pwr.io.observability;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Faza 6: traceId/correlationId w MDC + echo w nagłówku X-Request-Id.
 */
class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void generatesTraceIdWhenHeaderMissing() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/complaints");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            String traceId = MDC.get(CorrelationIdFilter.MDC_TRACE_ID);
            assertNotNull(traceId);
            assertEquals(32, traceId.length());
            assertEquals(traceId, MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID));
        });

        // wygenerowany traceId wyrzucił echo w odpowiedzi (request nagłówka nie miał)
        String echoed = response.getHeader(CorrelationIdFilter.REQUEST_ID_HEADER);
        assertNotNull(echoed);
        assertEquals(32, echoed.length());
        // MDC wyczyszczony po żądaniu (wątek z puli)
        assertNull(MDC.get(CorrelationIdFilter.MDC_TRACE_ID));
    }

    @Test
    void acceptsSanitizedIncomingHeader() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/complaints");
        request.addHeader(CorrelationIdFilter.REQUEST_ID_HEADER, "req-2026-11-20_abc.123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) ->
                assertEquals("req-2026-11-20_abc.123", MDC.get(CorrelationIdFilter.MDC_TRACE_ID)));

        assertEquals("req-2026-11-20_abc.123", response.getHeader(CorrelationIdFilter.REQUEST_ID_HEADER));
    }

    @Test
    void rejectsUnsafeOrOversizedHeaderAndGeneratesNew() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/complaints");
        request.addHeader(CorrelationIdFilter.REQUEST_ID_HEADER, "zzz<script>alert(1)</script>");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            String traceId = MDC.get(CorrelationIdFilter.MDC_TRACE_ID);
            assertNotNull(traceId);
            assertEquals(32, traceId.length());
        });
    }

    @Test
    void clearsMdcEvenWhenChainThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/boom");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try {
            filter.doFilter(request, response, (req, res) -> {
                throw new IllegalStateException("celowy wyjątek testu");
            });
        } catch (Exception expected) {
            //_IGNORED
        }
        assertNull(MDC.get(CorrelationIdFilter.MDC_TRACE_ID));
        assertNull(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID));
    }
}
