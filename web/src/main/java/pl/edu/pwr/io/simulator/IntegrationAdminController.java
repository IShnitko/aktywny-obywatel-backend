package pl.edu.pwr.io.simulator;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.DeliveryAttemptRepository;
import pl.edu.pwr.io.DeliveryRepository;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentPushClient;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionChannels;
import pl.edu.pwr.io.InstitutionIntegrationRepository;
import pl.edu.pwr.io.IntegrationOutbox;
import pl.edu.pwr.io.IntegrationOutboxRepository;
import pl.edu.pwr.io.RoutingService;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Monitor integracji dla Panelu Administracyjnego / Strefy Urzędnika
 * (Live Integration Inspector, scenariusz S7):
 *  - rejestr dostarczeń (outbox) z ponawianiem wysyłki pod tym samym Idempotency-Key,
 *  - dziennik komunikatów przychodzących (webhooki instytucji),
 *  - konsola Chaos Engineering (tryby instytucji: ONLINE / DELAY / DOWN),
 *  - skrzynka zewnętrzna instytucji PUSH + wyzwalanie webhooka we własnym formacie.
 */
@RestController
@RequestMapping("/api/admin/integration")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Integracja — monitor", description = "Rejestr dostarczeń, dziennik webhooków, symulator awarii (S7)")
@SecurityRequirement(name = "bearerAuth")
public class IntegrationAdminController {

    private final IntegrationOutboxRepository outboxRepository;
    private final IntegrationDeliveryService deliveryService;
    private final InboundMessageLogRepository inboundLogRepository;
    private final ExternalCaseRepository caseRepository;
    private final InboundWebhookService webhookService;
    private final InstitutionSimulatorService simulatorService;
    private final StatusMappingService statusMapping;
    private final DepartmentRepository departmentRepository;
    private final ComplaintsService complaintsService;
    private final RoutingService routingService;
    private final DepartmentPushClient pushClient;
    // Faza 5: kanoniczny rejestr dostarczeń + konfiguracja adapterów
    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final InstitutionIntegrationRepository integrationRepository;

    // ------------------------------------------------------------------
    // Rejestr dostarczeń (outbox, WF-89)
    // ------------------------------------------------------------------

    @GetMapping("/outbox")
    @Operation(summary = "Rejestr dostarczeń: ostatnie 100 prób doręczenia")
    public ResponseEntity<List<Map<String, Object>>> outbox() {
        return ResponseEntity.ok(outboxRepository.findTop100ByOrderByCreatedAtDesc()
                .stream().map(IntegrationAdminController::outboxView).toList());
    }

    /**
     * Ponów wysyłkę (WF-89): ponowne doręczenie POD TYM SAMYM Idempotency-Key —
     * zewnętrzny system rozpoznaje duplikat (200 OK, deduplikacja) i nie tworzy
     * drugiej sprawy w swoim systemie.
     */
    @PostMapping("/outbox/{id}/retry")
    @Operation(summary = "Ponów wysyłkę z rejestru dostarczeń (ten sam Idempotency-Key)")
    public ResponseEntity<Map<String, Object>> retry(@PathVariable Long id) {
        IntegrationOutbox entry = outboxRepository.findById(id).orElse(null);
        if (entry == null) {
            return ResponseEntity.notFound().build();
        }

        // Kanał PUSH: faktyczne ponowienie wywołania wychodzącego
        if ("REST_PUSH".equals(entry.getChannel())) {
            String apiUrl = departmentRepository.findByName(entry.getInstitutionName())
                    .map(Department::getApiUrl).orElse(null);

            DepartmentPushClient.PushResult result;
            if (apiUrl == null || apiUrl.isBlank()) {
                result = new DepartmentPushClient.PushResult(false, 0,
                        "Brak apiUrl instytucji — nie można ponowić wysyłki REST", false);
            } else {
                Map<String, Object> payloadMap = parsePayload(entry.getPayload());
                if (payloadMap.isEmpty()) {
                    result = new DepartmentPushClient.PushResult(false, 0,
                            "Brak zapisanego ładunku kanonicznego", false);
                } else {
                    result = pushClient.pushCanonical(apiUrl, payloadMap, entry.getIdempotencyKey());
                }
            }

            entry.setAttempts(entry.getAttempts() + 1);
            entry.setStatus(result.ok() ? "DELIVERED" : "FAILED");
            entry.setLastError(result.ok() ? null : result.description());
            entry.setUpdatedAt(LocalDateTime.now());
            outboxRepository.save(entry);
            log.info("Ponowiono wysyłkę outbox #{}: {} (Idempotency-Key={})",
                    id, entry.getStatus(), entry.getIdempotencyKey());
            return ResponseEntity.ok(Map.of(
                    "entry", outboxView(entry),
                    "message", result.ok()
                            ? "Wysyłka dostarczona (ponownie, bez duplikatu — Idempotency-Key)"
                            : "Ponowienie nieudane: " + result.description()));
        }

        // Kanały PULL/EMAIL: rejestracja doręczenia (bez zewnętrznego wywołania)
        entry.setAttempts(entry.getAttempts() + 1);
        entry.setStatus("DELIVERED");
        entry.setLastError(null);
        entry.setUpdatedAt(LocalDateTime.now());
        outboxRepository.save(entry);
        return ResponseEntity.ok(Map.of(
                "entry", outboxView(entry),
                "message", "Doręczenie rejestrowane lokalnie (kanał " + entry.getChannel() + ")"));
    }

    private static Map<String, Object> parsePayload(String json) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json == null ? "{}" : json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Map<String, Object> outboxView(IntegrationOutbox e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("complaintId", e.getComplaintId());
        m.put("institutionCode", e.getInstitutionCode());
        m.put("institutionName", e.getInstitutionName());
        m.put("channel", e.getChannel());
        m.put("idempotencyKey", e.getIdempotencyKey());
        m.put("status", e.getStatus());
        m.put("attempts", e.getAttempts());
        m.put("lastError", e.getLastError());
        m.put("payload", e.getPayload());
        m.put("createdAt", e.getCreatedAt());
        m.put("updatedAt", e.getUpdatedAt());
        return m;
    }

    // ------------------------------------------------------------------
    // Dziennik komunikatów przychodzących (webhooki)
    // ------------------------------------------------------------------

    @GetMapping("/inbound-log")
    @Operation(summary = "Dziennik webhooków instytucji (mapowanie statusów, odrzucenia)")
    public ResponseEntity<List<InboundMessageLog>> inboundLog() {
        return ResponseEntity.ok(inboundLogRepository.findTop100ByOrderByReceivedAtDesc());
    }

    // ------------------------------------------------------------------
    // Symulator zewnętrznych systemów — Chaos Engineering
    // ------------------------------------------------------------------

    @GetMapping("/simulator")
    @Operation(summary = "Stan symulatora: instytucje, kanały, klucze API (demo), słowniki statusów")
    public ResponseEntity<List<Map<String, Object>>> simulatorState() {
        List<Map<String, Object>> states = InstitutionChannels.ALL.stream()
                .<Map<String, Object>>map(spec -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", spec.code());
                    m.put("name", spec.fullName());
                    m.put("channel", spec.channel().name());
                    m.put("apiKey", spec.apiKey());
                    m.put("mode", simulatorService.modeOf(spec.code()).name());
                    m.put("inboxCount", caseRepository
                            .findByInstitutionCodeOrderByReceivedAtDesc(spec.code()).size());
                    m.put("statusDictionary", statusMapping.dictionary(spec.code()));
                    var dept = departmentRepository.findByName(spec.fullName());
                    m.put("apiUrl", dept.map(Department::getApiUrl).orElse(null));
                    m.put("email", dept.map(Department::getEmail).orElse(null));
                    // Faza 5: ID wydziału (POST /api/admin/institutions/{id}/test-connection)
                    // + konfiguracja adaptera integracji (adapter/auth/format/polling)
                    m.put("departmentId", dept.map(Department::getId).orElse(null));
                    var integrationCfg = dept.flatMap(d -> integrationRepository.findByDepartmentId(d.getId()));
                    m.put("adapterType", integrationCfg.map(i -> i.getAdapterType()).orElse(null));
                    m.put("authType", integrationCfg.map(i -> i.getAuthType()).orElse(null));
                    m.put("payloadFormat", integrationCfg.map(i -> i.getPayloadFormat()).orElse(null));
                    m.put("pollEnabled", integrationCfg.map(i -> i.isPollEnabled()).orElse(false));
                    return m;
                })
                .toList();
        return ResponseEntity.ok(states);
    }

    /**
     * Faza 5: kanoniczny rejestr dostarczeń (delivery + delivery_attempt) —
     * rozliczalność odpornego pipeline'u: status końcowy, łączna liczba prób,
     * klucz idempotencji i przebieg każdej próby (SUCCESS/FAILED/TIMEOUT/CIRCUIT_OPEN).
     */
    @GetMapping("/deliveries")
    @Operation(summary = "Rejestr dostarczeń (delivery) z rozliczeniem prób (delivery_attempt)")
    public ResponseEntity<List<Map<String, Object>>> deliveries() {
        return ResponseEntity.ok(deliveryRepository.findTop100ByOrderByCreatedAtDesc().stream()
                .<Map<String, Object>>map(d -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", d.getId());
                    m.put("complaintId", d.getComplaintId());
                    m.put("institutionCode", d.getInstitutionCode());
                    m.put("institutionName", d.getInstitutionName());
                    m.put("channel", d.getChannel());
                    m.put("adapter", d.getAdapter());
                    m.put("idempotencyKey", d.getIdempotencyKey());
                    m.put("status", d.getStatus());
                    m.put("attempts", d.getAttempts());
                    m.put("lastError", d.getLastError());
                    m.put("externalRef", d.getExternalRef());
                    m.put("externalStatus", d.getExternalStatus());
                    m.put("updatedAt", d.getUpdatedAt());
                    m.put("attemptsLog", deliveryAttemptRepository
                            .findByDeliveryIdOrderByAttemptNoAsc(d.getId()).stream()
                            .<Map<String, Object>>map(a -> Map.of(
                                    "attemptNo", a.getAttemptNo(),
                                    "outcome", a.getOutcome(),
                                    "statusCode", a.getStatusCode() != null ? a.getStatusCode() : 0,
                                    "detail", a.getDetail() != null ? a.getDetail() : "",
                                    "durationMs", a.getDurationMs() != null ? a.getDurationMs() : 0,
                                    "attemptedAt", String.valueOf(a.getAttemptedAt())))
                            .toList());
                    return m;
                })
                .toList());
    }

    @PostMapping("/simulator/{code}/mode")
    @Operation(summary = "Tryb zewnętrznego serwera instytucji: ONLINE | DELAY (>5s) | DOWN (503)")
    public ResponseEntity<Map<String, Object>> setMode(@PathVariable String code,
                                                       @RequestBody Map<String, String> body) {
        String mode = body.getOrDefault("mode", "ONLINE").trim().toUpperCase();
        try {
            simulatorService.setMode(code, InstitutionSimulatorService.Mode.valueOf(mode));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Nieznany tryb: " + mode));
        }
        return ResponseEntity.ok(Map.of(
                "code", code.toUpperCase(),
                "mode", simulatorService.modeOf(code).name()));
    }

    @GetMapping("/simulator/{code}/inbox")
    @Operation(summary = "Skrzynka zewnętrzna instytucji (sprawy zarejestrowane w jej systemie)")
    public ResponseEntity<List<Map<String, Object>>> externalInbox(@PathVariable String code) {
        List<Map<String, Object>> items = caseRepository
                .findByInstitutionCodeOrderByReceivedAtDesc(code.toUpperCase())
                .stream()
                .<Map<String, Object>>map(IntegrationAdminController::caseView)
                .toList();
        return ResponseEntity.ok(items);
    }

    /**
     * Ręka pracownika instytucji: wysłanie statusu WE WŁASNYM FORMACIE
     * (symulacja webhooka zewnętrznego systemu, np. ZAMKNIĘTE_POZYTYWNIE).
     */
    @PostMapping("/simulator/{code}/cases/{caseId}/external-status")
    @Operation(summary = "Webhook instytucji: status zewnętrzny → mapowanie → status portalu")
    public ResponseEntity<InboundWebhookService.WebhookResult> sendExternalStatus(
            @PathVariable String code,
            @PathVariable Long caseId,
            @RequestBody Map<String, String> body) {

        InboundWebhookService.ExternalStatusUpdate update = new InboundWebhookService.ExternalStatusUpdate(
                String.valueOf(caseId),
                null,
                body.getOrDefault("externalStatus", ""),
                body.getOrDefault("officialResponse", ""),
                body.getOrDefault("operatorName", ""));
        InboundWebhookService.WebhookResult result = webhookService.process(code, update, "SIMULATOR");
        return ResponseEntity.ok(result);
    }

    /** Kolejka zgłoszeń instytucji (konsola urzędnika) — pełne DTO portalu. */
    @GetMapping("/simulator/{code}/complaints")
    @Operation(summary = "Zgłoszenia skierowane do instytucji (pełne DTO portalu)")
    public ResponseEntity<List<ComplaintResponseDto>> institutionComplaints(@PathVariable String code) {
        return InstitutionChannels.byCode(code)
                .map(spec -> ResponseEntity.ok(complaintsService.getByIds(
                        routingService.getComplaintIdsForDepartment(spec.fullName()), null)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static Map<String, Object> caseView(ExternalCase c) {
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
    }
}
