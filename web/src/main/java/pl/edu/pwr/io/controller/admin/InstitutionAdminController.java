package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.Delivery;
import pl.edu.pwr.io.DeliveryAttempt;
import pl.edu.pwr.io.DeliveryAttemptRepository;
import pl.edu.pwr.io.DeliveryRepository;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionConnectionTester;
import pl.edu.pwr.io.InstitutionIntegrationService;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.controller.CurrentUserResolver;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Panel administratora — konfiguracja instytucji i integracji (Faza 5):
 *
 *  POST /{id}/test-connection — test dostępności i autoryzacji systemu instytucji
 *      (SSRF guard przed wywołaniem; OAuth client_credentials weryfikowany pełnym
 *      przepływem tokena; wynik z latencją i kodem HTTP),
 *  GET/PUT /{id}/integration — konfiguracja adaptera (REST_PUSH / OPEN311 / TEMPLATE /
 *      EMAIL), autoryzacji (API_KEY / OAUTH_CC), formatu JSON/XML, szablonu mapowania
 *      pól i szyfrowanego sekretu (AES-256-GCM),
 *  GET /{id}/deliveries — rejestr dostarczeń instytucji (delivery) z rozliczeniem
 *      prób (delivery_attempt).
 */
@RestController
@RequestMapping("/api/admin/institutions")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Instytucje — integracje (Panel Administratora)",
        description = "Test połączenia, konfiguracja adapterów, rejestr dostarczeń (Faza 5)")
@SecurityRequirement(name = "bearerAuth")
public class InstitutionAdminController {

    private final DepartmentRepository departmentRepository;
    private final InstitutionConnectionTester connectionTester;
    private final InstitutionIntegrationService integrationService;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final AuditService audit;
    private final CurrentUserResolver currentUser;
    private final jakarta.servlet.http.HttpServletRequest request;

    /* ===================== Test połączenia ===================== */

    public record ConnectionTestResult(
            boolean ok, boolean reachable, Boolean authValid, Integer httpStatus,
            long latencyMs, String target, String message, String testedAt) {}

    @PostMapping("/{id}/test-connection")
    @Operation(summary = "Test dostępności i autoryzacji systemu zewnętrznego instytucji (SSRF-guarded)")
    public ResponseEntity<ConnectionTestResult> testConnection(@PathVariable Long id) {
        Department department = departmentRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Wydział nie istnieje"));

        InstitutionConnectionTester.TestResult result = connectionTester.test(department);

        audit.record(AuditAction.INSTITUTION_CONNECTION_TESTED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id,
                Map.of("ok", String.valueOf(result.ok()),
                        "status", String.valueOf(result.httpStatus()),
                        "latencyMs", String.valueOf(result.latencyMs())),
                AuditService.hashIp(request.getRemoteAddr()));

        return ResponseEntity.ok(new ConnectionTestResult(
                result.ok(), result.reachable(), result.authValid(), result.httpStatus(),
                result.latencyMs(), result.target(), result.message(),
                LocalDateTime.now().toString()));
    }

    /* ===================== Konfiguracja adaptera integracji ===================== */

    @GetMapping("/{id}/integration")
    @Operation(summary = "Konfiguracja adaptera integracji instytucji (sekrety maskowane)")
    public ResponseEntity<InstitutionIntegrationService.IntegrationConfig> getIntegration(@PathVariable Long id) {
        requireDepartment(id);
        return ResponseEntity.ok(integrationService.getView(id));
    }

    @PutMapping("/{id}/integration")
    @Operation(summary = "Zapis konfiguracji adaptera integracji (adapter, autoryzacja, szablon pól, sekret)")
    public ResponseEntity<InstitutionIntegrationService.IntegrationConfig> saveIntegration(
            @PathVariable Long id,
            @RequestBody InstitutionIntegrationService.IntegrationConfig config) {
        requireDepartment(id);
        var saved = integrationService.save(id, config);
        audit.record(AuditAction.INSTITUTION_INTEGRATION_CONFIG_UPDATED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id,
                Map.of("adapter", String.valueOf(saved.adapterType()),
                        "auth", String.valueOf(saved.authType()),
                        "format", String.valueOf(saved.payloadFormat())),
                AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/{id}/integration")
    @Operation(summary = "Usunięcie konfiguracji adaptera (powrót na zachowanie domyślne)")
    public ResponseEntity<Void> deleteIntegration(@PathVariable Long id) {
        requireDepartment(id);
        integrationService.delete(id);
        return ResponseEntity.noContent().build();
    }

    /* ===================== Rejestr dostarczeń (Faza 5) ===================== */

    @GetMapping("/{id}/deliveries")
    @Operation(summary = "Rejestr dostarczeń instytucji (delivery) z rozliczeniem prób (delivery_attempt)")
    public ResponseEntity<List<Map<String, Object>>> deliveries(@PathVariable Long id) {
        Department department = requireDepartment(id);
        List<Map<String, Object>> views = deliveryRepository
                .findByInstitutionNameOrderByCreatedAtDesc(department.getName())
                .stream()
                .map(this::deliveryView)
                .toList();
        return ResponseEntity.ok(views);
    }

    @GetMapping("/deliveries/{deliveryId}/attempts")
    @Operation(summary = "Rozliczenie prób dostarczenia (delivery_attempt)")
    public ResponseEntity<List<Map<String, Object>>> attempts(@PathVariable Long deliveryId) {
        return ResponseEntity.ok(deliveryAttemptRepository
                .findByDeliveryIdOrderByAttemptNoAsc(deliveryId).stream()
                .map(InstitutionAdminController::attemptView)
                .toList());
    }

    /* ===================== Widoki ===================== */

    private Map<String, Object> deliveryView(Delivery d) {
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
        m.put("createdAt", d.getCreatedAt());
        m.put("updatedAt", d.getUpdatedAt());
        m.put("attemptsLog", deliveryAttemptRepository.findByDeliveryIdOrderByAttemptNoAsc(d.getId())
                .stream().map(InstitutionAdminController::attemptView).toList());
        return m;
    }

    private static Map<String, Object> attemptView(DeliveryAttempt a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("attemptNo", a.getAttemptNo());
        m.put("outcome", a.getOutcome());
        m.put("statusCode", a.getStatusCode());
        m.put("detail", a.getDetail());
        m.put("durationMs", a.getDurationMs());
        m.put("attemptedAt", a.getAttemptedAt());
        return m;
    }

    private Department requireDepartment(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Wydział nie istnieje"));
    }
}
