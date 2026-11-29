package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@DisplayName("Open311 GeoReport v2 — mapowanie pól i polling statusu (Faza 5)")
class Open311AdapterTest {

    private final OutboundHttpClient httpClient = Mockito.mock(OutboundHttpClient.class);
    private final Open311Adapter adapter = new Open311Adapter(httpClient, new PayloadTemplateMapper());

    @Test
    @DisplayName("buildServiceRequestFields: kanoniczne pola → pola Open311 (service_code, lat/long, agent_id)")
    void mapsCanonicalFieldsToOpen311() {
        Map<String, Object> canonical = Map.of(
                "complaintId", 5L,
                "idempotencyKey", "idem-complaint-5-zzm",
                "title", "Pochylony słup",
                "description", "Słup pochylony nad chodnikiem",
                "category", "roads",
                "address", "ul. Testowa 5",
                "latitude", 51.1,
                "longitude", 17.03,
                "urgent", true,
                "routedAt", "2026-11-20T10:00:00");

        Map<String, Object> fields = adapter.buildServiceRequestFields(canonical, "key-123");

        assertEquals("key-123", fields.get("api_key"));
        assertEquals("roads", fields.get("service_code"));
        assertEquals("ul. Testowa 5", fields.get("address_string"));
        assertEquals("idem-complaint-5-zzm", fields.get("agent_id"));
        assertEquals(51.1, fields.get("lat"));
        assertEquals(17.03, fields.get("long"));
        assertEquals("urgent", fields.get("attribute[urgency]"));
        assertTrue(String.valueOf(fields.get("description")).contains("Pochylony słup"));
    }

    @Test
    @DisplayName("buildServiceRequestFields: brak współrzędnych → pola lat/long pominięte")
    void omitsCoordinatesWhenAbsent() {
        Map<String, Object> canonical = Map.of(
                "idempotencyKey", "idem-1", "title", "T", "description", "D",
                "category", "water", "address", "A");

        Map<String, Object> fields = adapter.buildServiceRequestFields(canonical, null);

        assertFalse(fields.containsKey("lat"));
        assertFalse(fields.containsKey("long"));
        assertFalse(fields.containsKey("attribute[urgency]"));
        assertEquals("water", fields.get("service_code"));
    }

    @Test
    @DisplayName("fetchServiceRequest: status open/closed + status_notes (polling)")
    void pollsServiceRequestStatus() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200,
                        "[{\"service_request_id\":\"SR-9\",\"status\":\"closed\","
                                + "\"status_notes\":\"Naprawiono dnia następnego\"}]"));

        Open311Adapter.StatusResult result = adapter.fetchServiceRequest(
                "http://localhost:8099/georeport/v2", "JSON", "SR-9", null);

        assertTrue(result.ok());
        assertEquals("closed", result.externalStatus());
        assertTrue(result.statusNotes().contains("Naprawiono"));
        assertEquals("SR-9", result.serviceRequestId());
    }

    @Test
    @DisplayName("fetchServiceRequest: 404 → ok=false bez wyjątku")
    void handlesMissingServiceRequest() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                new OutboundHttpClient.Response(404, "{}", false, null));

        Open311Adapter.StatusResult result = adapter.fetchServiceRequest(
                "http://localhost:8099/georeport/v2", "JSON", "SR-404", null);

        assertFalse(result.ok());
        assertEquals(404, result.statusCode());
    }

    @Test
    @DisplayName("fetchServiceRequest: błąd transportowy → ok=false z opisem")
    void surfacesTransportError() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.transport("Transport: Read timed out"));

        Open311Adapter.StatusResult result = adapter.fetchServiceRequest(
                "http://localhost:8099/georeport/v2", "JSON", "SR-9", null);

        assertFalse(result.ok());
        assertTrue(result.detail().contains("timed out"));
    }

    @Test
    @DisplayName("fetchServiceList: odpowiedź 200 dla testu połączenia")
    void fetchesServiceListForConnectionTest() {
        when(httpClient.exchange(any(OutboundHttpClient.RequestSpec.class))).thenReturn(
                OutboundHttpClient.Response.ok(200, "{\"services\":[]}"));

        OutboundHttpClient.Response response = adapter.fetchServiceList(
                "http://localhost:8099/georeport/v2", "JSON", null);

        assertTrue(response.successful());
        assertEquals(200, response.statusCode());
    }
}
