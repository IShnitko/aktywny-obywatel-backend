package pl.edu.pwr.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Adapter Open311 GeoReport v2 (Faza 5) — otwarty standard zgłoszeń miejskich
 * (service requests). Konfiguracja instytucji: apiUrl = baza endpointu
 * GeoReport v2 (np. {@code https://api.miasto.pl/georeport/v2}), format JSON/XML.
 *
 * Odpowiedzialności:
 *  - buildServiceRequestFields: mapowanie pól kanonicznych → pola Open311
 *    (service_code, lat/long, address_string, description, agent_id = klucz
 *    idempotencji WF-87); POST {apiUrl}/requests.{fmt} wykonuje odporny pipeline
 *    (CircuitBreaker/Retry/TimeLimiter) na zbudowanym ładunku;
 *  - fetchServiceRequest: polling statusu zewnętrznego GET {apiUrl}/requests/{id}.{fmt}
 *    (open/closed + status_notes), mapowany słownikiem instytucji (WF-85);
 *  - fetchServiceList: katalog usług — cel testu „Testuj połączenie".
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class Open311Adapter {

    /** Wynik pollingu statusu zewnętrznego. */
    public record StatusResult(boolean ok, int statusCode, String externalStatus,
                               String statusNotes, String serviceRequestId, String detail) {}

    private final OutboundHttpClient httpClient;
    private final PayloadTemplateMapper templateMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Pola kanoniczne → pola Open311 (GeoReport v2, POST /requests). */
    public Map<String, Object> buildServiceRequestFields(Map<String, Object> canonical, String apiKey) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("api_key", apiKey);
        fields.put("service_code", stringOf(canonical.get("category")));
        fields.put("description", stringOf(canonical.get("title")) + ": " + stringOf(canonical.get("description")));
        fields.put("address_string", stringOf(canonical.get("address")));
        fields.put("email", stringOf(canonical.get("reporterEmail")));
        fields.put("agent_id", stringOf(canonical.get("idempotencyKey")));
        fields.put("requested_datetime", stringOf(canonical.get("routedAt")));
        Object lat = canonical.get("latitude");
        Object lon = canonical.get("longitude");
        if (lat != null && lon != null) {
            fields.put("lat", lat);
            fields.put("long", lon);
        }
        if (Boolean.TRUE.equals(canonical.get("urgent"))) {
            fields.put("attribute[urgency]", "urgent");
        }
        return fields;
    }

    /** Polling pojedynczego service request (GET /requests/{id}.{fmt}). */
    public StatusResult fetchServiceRequest(String apiUrl, String format, String serviceRequestId,
                                            String bearerToken) {
        boolean xml = "XML".equalsIgnoreCase(format);
        String url = joinUrl(apiUrl, "requests/" + urlEncode(serviceRequestId) + "." + (xml ? "xml" : "json"));
        OutboundHttpClient.Response response = httpClient.exchange(new OutboundHttpClient.RequestSpec(
                "GET", url, bearerToken != null ? Map.of("Authorization", "Bearer " + bearerToken) : Map.of(),
                null, null));
        if (response.transportError()) {
            return new StatusResult(false, 0, null, null, serviceRequestId, response.errorMessage());
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            return new StatusResult(false, response.statusCode(), null, null, serviceRequestId,
                    "HTTP " + response.statusCode());
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(response.body());
        } catch (Exception e) {
            return new StatusResult(false, response.statusCode(), null, null, serviceRequestId,
                    "Nieprawidłowa odpowiedź XML/JSON: " + e.getMessage());
        }
        JsonNode request = node.isArray() && node.size() > 0 ? node.get(0) : node;
        String status = request.path("status").asText(null);
        String notes = request.path("status_notes").asText(null);
        return new StatusResult(status != null, response.statusCode(), status,
                notes == null ? "" : notes, request.path("service_request_id").asText(serviceRequestId), "OK");
    }

    /** Katalog usług (lity test dostępności instytucji Open311). */
    public OutboundHttpClient.Response fetchServiceList(String apiUrl, String format, String bearerToken) {
        String url = joinUrl(apiUrl, "services." + ("XML".equalsIgnoreCase(format) ? "xml" : "json"));
        return httpClient.exchange(new OutboundHttpClient.RequestSpec(
                "GET", url, bearerToken != null ? Map.of("Authorization", "Bearer " + bearerToken) : Map.of(),
                null, null));
    }

    private static String joinUrl(String base, String path) {
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return b + "/" + path;
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String stringOf(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
