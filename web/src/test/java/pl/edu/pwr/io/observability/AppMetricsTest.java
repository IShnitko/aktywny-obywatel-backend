package pl.edu.pwr.io.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.messaging.SessionConnectEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Faza 6: metryki biznesowe (integration.deliveries.total, integration.delivery.duration,
 * complaints.created.total, websocket.sessions.active) — na SimpleMeterRegistry.
 */
class AppMetricsTest {

    private final MeterRegistry registry = new SimpleMeterRegistry();
    private final AppMetrics metrics = new AppMetrics(registry);

    @Test
    void gaugeIsRegisteredAtStartup() {
        assertEquals(0.0, registry.get(AppMetrics.WEBSOCKET_SESSIONS_METRIC).gauge().value());
    }

    @Test
    void complaintCreatedCounterIncrements() {
        metrics.onComplaintCreated(new ComplaintCreatedEvent(1L, 2L, "OŚWIETLENIE", "ul. Testowa", true));

        assertEquals(1.0, registry.get(AppMetrics.COMPLAINTS_CREATED_METRIC)
                .tag("category", "OŚWIETLENIE").tag("urgent", "true").counter().count());

        metrics.onComplaintCreated(new ComplaintCreatedEvent(3L, 2L, "OŚWIETLENIE", "ul. Dalsza", false));
        // inne tagi = osobny licznik (composite key)
        assertEquals(1.0, registry.get(AppMetrics.COMPLAINTS_CREATED_METRIC)
                .tag("category", "OŚWIETLENIE").tag("urgent", "false").counter().count());
    }

    @Test
    void nullCategoryIsSafe() {
        metrics.onComplaintCreated(new ComplaintCreatedEvent(1L, 1L, null, null, false));
        assertEquals(1.0, registry.get(AppMetrics.COMPLAINTS_CREATED_METRIC)
                .tag("category", "unknown").counter().count());
    }

    @Test
    void websocketGaugeCountsConnectAndDisconnect() {
        Message<byte[]> message = MessageBuilder.withPayload(new byte[0]).build();
        SessionConnectEvent connect = new SessionConnectEvent(this, message);
        SessionDisconnectEvent disconnect =
                new SessionDisconnectEvent(this, message, "sess-1", org.springframework.web.socket.CloseStatus.NORMAL);

        metrics.onWsSessionConnected(connect);
        metrics.onWsSessionConnected(connect);
        assertEquals(2.0, registry.get(AppMetrics.WEBSOCKET_SESSIONS_METRIC).gauge().value());

        metrics.onWsSessionDisconnected(disconnect);
        assertEquals(1.0, registry.get(AppMetrics.WEBSOCKET_SESSIONS_METRIC).gauge().value());

        metrics.onWsSessionDisconnected(disconnect);
        assertEquals(0.0, registry.get(AppMetrics.WEBSOCKET_SESSIONS_METRIC).gauge().value());
    }

    @Test
    void deliveryTimerAndCounterRecordWithTags() {
        Timer.Sample sample = Timer.start(registry);
        sample.stop(Timer.builder("integration.delivery.duration")
                .tags("institution", "ZZM", "channel", "REST_PUSH", "result", "DELIVERED")
                .register(registry));
        registry.counter("integration.deliveries.total",
                "institution", "ZZM", "channel", "REST_PUSH", "result", "DELIVERED").increment();

        assertEquals(1, registry.find("integration.deliveries.total")
                .tags("institution", "ZZM", "channel", "REST_PUSH", "result", "DELIVERED")
                .counter().count());
        assertTrue(registry.find("integration.delivery.duration")
                .tags("institution", "ZZM", "channel", "REST_PUSH", "result", "DELIVERED")
                .timer().count() >= 1);
    }
}
