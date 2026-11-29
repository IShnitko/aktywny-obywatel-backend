package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.InstitutionChannels;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Symulator Systemów Zewnętrznych — punkt wejścia „prawdziwego" systemu
 * instytucji (scenariusz S7). Nasz moduł routingu wysyła tu CanonicalComplaintPayload
 * wywołaniem wychodzącym (REST PUSH) z nagłówkami X-Api-Key i Idempotency-Key.
 * Symulator:
 *  - wymusza poprawny klucz wychodzący (jak produkcyjny system urzędu),
 *  - odtwarza awarie (503) i opóźnienia (>5 s → timeout klienta) wg trybu Chaos Engineering,
 *  - rozpoznaje duplikaty po Idempotency-Key (WF-87, WNF-50) i nie tworzy drugiej sprawy.
 */
@RestController
@RequestMapping("/external-simulator")
@RequiredArgsConstructor
@Slf4j
public class ExternalSimulatorController {

    private final ExternalCaseRepository caseRepository;
    private final InstitutionSimulatorService simulatorService;

    @Value("${integration.outbound-api-key:}")
    private String outboundApiKey;

    /**
     * Ingest wywołania wychodzącego z portalu. Zwraca:
     *  401 — zły klucz X-Api-Key; 503 — awaria (tryb DOWN); 200 z deduplicated=true —
     *  duplikat (ta sama sprawa); 201 — sprawa zarejestrowana.
     */
    @PostMapping(value = "/institutions/{code}/inbox", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> ingest(
            @PathVariable String code,
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) Map<String, Object> payload) {

        String normalized = code == null ? "" : code.trim().toUpperCase();

        // Uwierzytelnienie systemu portalu (klucz wychodzący) — jak w produkcji
        if (outboundApiKey != null && !outboundApiKey.isBlank()
                && (apiKey == null || !apiKey.equals(outboundApiKey))) {
            return respond(normalized, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Nieprawidłowy lub brakujący nagłówek X-Api-Key", null);
        }

        // Chaos engineering: awaria serwera instytucji (rzucenie 503) / opóźnienie (sen)
        try {
            simulatorService.applyChaos(normalized);
        } catch (InstitutionSimulatorService.SimulatorUnavailableException e) {
            return respond(normalized, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "Awaria serwera instytucji " + normalized + " (tryb DOWN)", null);
        }

        String idem = idempotencyKey != null && !idempotencyKey.isBlank()
                ? idempotencyKey
                : "idem-" + normalized + "-" + System.currentTimeMillis();

        // Idempotencja (WF-87): duplikat nie tworzy drugiej sprawy
        var existing = caseRepository.findByInstitutionCodeAndIdempotencyKey(normalized, idem);
        if (existing.isPresent()) {
            log.info("SYMULATOR {}: duplikat wysyłki (Idempotency-Key={}) — deduplikacja", normalized, idem);
            Map<String, Object> body = body(normalized, "DEDUPLICATED",
                    "Sprawa już zarejestrowana w systemie instytucji (200 OK, deduplikacja)");
            body.put("deduplicated", true);
            body.put("externalCaseId", existing.get().getId());
            body.put("complaintId", existing.get().getComplaintId());
            return ResponseEntity.ok(body);
        }

        ExternalCase externalCase = new ExternalCase();
        externalCase.setInstitutionCode(normalized);
        externalCase.setComplaintId(longOf(payload, "complaintId"));
        externalCase.setIdempotencyKey(idem);
        externalCase.setTitle(str(payload, "title"));
        externalCase.setDescription(str(payload, "description"));
        externalCase.setCategory(str(payload, "category"));
        externalCase.setAddress(str(payload, "address"));
        externalCase.setUrgent(Boolean.TRUE.equals(payload != null && Boolean.TRUE.equals(payload.get("urgent"))));
        externalCase.setCanonicalStatus("ROUTED");
        externalCase.setExternalStatus("ZAREJESTROWANE");
        externalCase.setPayload(payload == null ? "{}" : String.valueOf(toJson(payload)));
        externalCase.setReceivedAt(LocalDateTime.now());
        externalCase.setUpdatedAt(LocalDateTime.now());
        ExternalCase saved = caseRepository.save(externalCase);

        log.info("SYMULATOR {}: zarejestrowano sprawę #{} (zgłoszenie #{}, Idempotency-Key={})",
                normalized, saved.getId(), saved.getComplaintId(), idem);

        Map<String, Object> body = body(normalized, "REGISTERED",
                "Sprawa zarejestrowana w systemie instytucji (201 Created)");
        body.put("deduplicated", false);
        body.put("externalCaseId", saved.getId());
        body.put("complaintId", saved.getComplaintId());
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    /** Podgląd skrzynki instytucji (inspektor integracji). */
    @GetMapping("/institutions/{code}/inbox")
    public ResponseEntity<List<Map<String, Object>>> inbox(@PathVariable String code) {
        String normalized = code == null ? "" : code.trim().toUpperCase();
        List<Map<String, Object>> items = caseRepository
                .findByInstitutionCodeOrderByReceivedAtDesc(normalized)
                .stream()
                .<Map<String, Object>>map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", c.getId());
                    m.put("complaintId", c.getComplaintId());
                    m.put("idempotencyKey", c.getIdempotencyKey());
                    m.put("title", c.getTitle());
                    m.put("description", c.getDescription());
                    m.put("category", c.getCategory());
                    m.put("address", c.getAddress());
                    m.put("urgent", c.isUrgent());
                    m.put("externalStatus", c.getExternalStatus());
                    m.put("canonicalStatus", c.getCanonicalStatus());
                    m.put("officialResponse", c.getOfficialResponse());
                    m.put("receivedAt", c.getReceivedAt());
                    m.put("payload", c.getPayload());
                    return m;
                })
                .toList();
        return ResponseEntity.ok(items);
    }

    /** Stan symulatora (tryby Chaos Engineering) — używany przez Live Integration Inspector. */
    @GetMapping("/state")
    public ResponseEntity<List<Map<String, Object>>> state() {
        List<Map<String, Object>> states = InstitutionChannels.ALL.stream()
                .<Map<String, Object>>map(spec -> {
                    var inbox = caseRepository.findByInstitutionCodeOrderByReceivedAtDesc(spec.code());
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", spec.code());
                    m.put("name", spec.fullName());
                    m.put("channel", spec.channel().name());
                    m.put("mode", simulatorService.modeOf(spec.code()).name());
                    m.put("inboxCount", inbox.size());
                    return m;
                })
                .toList();
        return ResponseEntity.ok(states);
    }

    // ------------------------------------------------------------------
    // Faza 5: Open311 GeoReport v2 (standard service requests)
    // ------------------------------------------------------------------

    private static final List<Map<String, String>> OPEN311_SERVICE_LIST = List.of(
            Map.of("service_code", "roads", "service_name", "Usługi drogowe", "group", "infrastruktura"),
            Map.of("service_code", "greenery", "service_name", "Zieleń miejska", "group", "infrastruktura"),
            Map.of("service_code", "water", "service_name", "Wodociągi i kanalizacja", "group", "infrastruktura"),
            Map.of("service_code", "cleaning", "service_name", "Utrzymanie czystości", "group", "porządek"),
            Map.of("service_code", "transport", "service_name", "Transport publiczny", "group", "mobility"));

    /** Katalog usług Open311 (GET /services.{fmt}) — cel testu „Testuj połączenie". */
    @GetMapping("/institutions/{code}/georeport/v2/services.{format}")
    public ResponseEntity<?> open311Services(@PathVariable String code, @PathVariable String format) {
        String normalized = code == null ? "" : code.trim().toUpperCase();
        simulatorService.applyChaos(normalized); // chaos: DOWN/DELAY jak w produkcji
        if ("xml".equalsIgnoreCase(format)) {
            StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><services>\n");
            for (Map<String, String> s : OPEN311_SERVICE_LIST) {
                xml.append("  <service><service_code>").append(s.get("service_code"))
                        .append("</service_code><service_name>").append(s.get("service_name"))
                        .append("</service_name></service>\n");
            }
            xml.append("</services>");
            return ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_XML)
                    .body(xml.toString());
        }
        return ResponseEntity.ok(Map.of("services", OPEN311_SERVICE_LIST, "institution", normalized));
    }

    /**
     * Utworzenie service request (POST /requests.{fmt}) — standard Open311 GeoReport v2.
     * Autoryzacja: X-Api-Key (nagłówek) lub pole api_key. Idempotencja (WF-87):
     * nagłówek Idempotency-Key lub pole agent_id — duplikat zwraca tę samą sprawę.
     */
    @PostMapping("/institutions/{code}/georeport/v2/requests.{format}")
    public ResponseEntity<?> open311Create(@PathVariable String code, @PathVariable String format,
                                           @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
                                           @RequestHeader(value = "Idempotency-Key", required = false) String idemHeader,
                                           @RequestBody(required = false) Map<String, Object> payload) {
        String normalized = code == null ? "" : code.trim().toUpperCase();
        String bodyApiKey = str(payload, "api_key");
        if (outboundApiKey != null && !outboundApiKey.isBlank()
                && (apiKey == null || !apiKey.equals(outboundApiKey))
                && (bodyApiKey == null || !bodyApiKey.equals(outboundApiKey))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid api_key (Open311)"));
        }
        try {
            simulatorService.applyChaos(normalized);
        } catch (InstitutionSimulatorService.SimulatorUnavailableException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Institution down (Open311)"));
        }

        String idempotencyKey = str(payload, "agent_id") != null ? str(payload, "agent_id") : idemHeader;
        if (existingCase(normalized, idempotencyKey) != null) {
            ExternalCase existing = existingCase(normalized, idempotencyKey);
            return ResponseEntity.ok(open311RequestView(existing, "DEDUPLICATED (Idempotency-Key)", false));
        }

        ExternalCase created = new ExternalCase();
        created.setInstitutionCode(normalized);
        created.setComplaintId(longOf(payload, "complaintId"));
        created.setIdempotencyKey(idempotencyKey != null ? idempotencyKey
                : "open311-" + normalized + "-" + System.currentTimeMillis());
        created.setTitle(str(payload, "description"));
        created.setDescription(str(payload, "description"));
        created.setCategory(str(payload, "service_code"));
        created.setAddress(str(payload, "address_string"));
        created.setUrgent("urgent".equalsIgnoreCase(str(payload, "attribute[urgency]")));
        created.setCanonicalStatus("ROUTED");
        created.setExternalStatus("open");
        created.setPayload(payload == null ? "{}" : String.valueOf(toJson(payload)));
        created.setReceivedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        ExternalCase saved = caseRepository.save(created);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(open311RequestView(saved, "REGISTERED (Open311 GeoReport v2)", true));
    }

    /** Polling service request (GET /requests/{id}.{fmt}) — statusy open/closed (Open311). */
    @GetMapping("/institutions/{code}/georeport/v2/requests/{serviceRequestId}.{format}")
    public ResponseEntity<?> open311Status(@PathVariable String code,
                                           @PathVariable String serviceRequestId,
                                           @PathVariable String format) {
        String normalized = code == null ? "" : code.trim().toUpperCase();
        try {
            simulatorService.applyChaos(normalized);
        } catch (InstitutionSimulatorService.SimulatorUnavailableException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Institution down (Open311)"));
        }
        ExternalCase c = caseRepository.findById(Long.valueOf(serviceRequestId))
                .filter(x -> x.getInstitutionCode().equalsIgnoreCase(normalized))
                .orElse(null);
        if (c == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(open311RequestView(c, null, false));
    }

    private ExternalCase existingCase(String code, String idempotencyKey) {
        return idempotencyKey == null ? null
                : caseRepository.findByInstitutionCodeAndIdempotencyKey(code, idempotencyKey).orElse(null);
    }

    private static Map<String, Object> open311RequestView(ExternalCase c, String message, boolean created) {
        boolean closed = "RESOLVED".equals(c.getCanonicalStatus())
                || "ARCHIVED".equals(c.getCanonicalStatus());
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("service_request_id", String.valueOf(c.getId()));
        view.put("status", closed ? "closed" : "open");
        view.put("status_notes", c.getOfficialResponse());
        view.put("service_code", c.getCategory());
        view.put("address_string", c.getAddress());
        view.put("description", c.getDescription());
        view.put("requested_datetime", c.getReceivedAt());
        view.put("updated_datetime", c.getUpdatedAt());
        view.put("agent_id", c.getIdempotencyKey());
        if (message != null) {
            view.put("message", message);
            view.put("created", created);
        }
        return view;
    }

    private static ResponseEntity<Map<String, Object>> respond(String code, HttpStatus status,
                                                               String result, String message, Long complaintId) {
        Map<String, Object> body = body(code, result, message);
        if (complaintId != null) body.put("complaintId", complaintId);
        return ResponseEntity.status(status).body(body);
    }

    private static Map<String, Object> body(String code, String result, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("institution", code);
        body.put("result", result);
        body.put("message", message);
        body.put("simulatorTime", LocalDateTime.now().toString());
        return body;
    }

    private static Long longOf(Map<String, Object> payload, String key) {
        if (payload == null) return null;
        Object v = payload.get(key);
        if (v instanceof Number n) return n.longValue();
        try {
            return v == null ? null : Long.valueOf(String.valueOf(v));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String str(Map<String, Object> payload, String key) {
        Object v = payload == null ? null : payload.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private static Object toJson(Map<String, Object> payload) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        } catch (Exception e) {
            return payload;
        }
    }
}
