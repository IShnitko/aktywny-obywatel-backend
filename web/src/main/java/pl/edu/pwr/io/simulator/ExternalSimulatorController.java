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
