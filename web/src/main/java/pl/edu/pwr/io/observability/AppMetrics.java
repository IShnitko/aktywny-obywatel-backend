package pl.edu.pwr.io.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Metryki biznesowe aplikacji (Faza 6, Micrometer → /actuator/prometheus):
 *
 *  - {@code complaints.created.total}  — licznik zgłoszeń (tagi: category, urgent);
 *    źródłem jest zdarzenie domenowe ComplaintCreatedEvent (moduł events) —
 *    metryka nie kopiuje logiki modułu complaints, tylko słucha zdarzeń;
 *  - {@code websocket.sessions.active} — gauge aktywnych sesji STOMP
 *    (SessionConnectEvent / SessionDisconnectEvent);
 *  - metryki integracji (integration.deliveries.total, integration.delivery.duration)
 *    instrumentowane bezpośrednio w IntegrationDeliveryService (moduł web/simulator).
 */
@Component
public class AppMetrics {

    static final String COMPLAINTS_CREATED_METRIC = "complaints.created.total";
    static final String WEBSOCKET_SESSIONS_METRIC = "websocket.sessions.active";

    private final MeterRegistry registry;

    /** Aktywne sesje STOMP (CONNECT / DISCONNECT). */
    private final AtomicInteger activeWsSessions = new AtomicInteger();

    public AppMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder(WEBSOCKET_SESSIONS_METRIC, activeWsSessions, AtomicInteger::get)
                .description("Liczba aktywnych sesji WebSocket/STOMP")
                .register(registry);
    }

    /** Zgłoszenie utworzone — zdarzenie domenowe z modułu complaints (przez events).
     *  @ApplicationModuleListener (jak pozostałe konsumenci zdarzeń w projekcie):
     *  wywołanie asynchroniczne po commit — metryka liczy tylko faktycznie zapisane zgłoszenia. */
    @org.springframework.modulith.events.ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        registry.counter(COMPLAINTS_CREATED_METRIC,
                        "category", safe(event != null ? event.category() : null),
                        "urgent", event != null && event.urgent() ? "true" : "false")
                .increment();
    }

    @EventListener
    public void onWsSessionConnected(SessionConnectEvent event) {
        activeWsSessions.incrementAndGet();
    }

    @EventListener
    public void onWsSessionDisconnected(SessionDisconnectEvent event) {
        activeWsSessions.decrementAndGet();
    }

    private static String safe(String tagValue) {
        return tagValue == null || tagValue.isBlank() ? "unknown" : tagValue;
    }
}
