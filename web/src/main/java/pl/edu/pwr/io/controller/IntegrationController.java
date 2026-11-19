package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintStatus;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.RouteDecision;
import pl.edu.pwr.io.RoutingService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.config.ApiKeyAuthFilter;

import java.util.List;

/**
 * Endpointy integracyjne dla zewnętrznych systemów urzędów (mock).
 * Każdy urząd ma własny klucz API (X-Api-Key). Wydział jest ustalany NA PODSTAWIE KLUCZA
 * (nie z parametru), a urząd może operować wyłącznie na zgłoszeniach swojego wydziału.
 */
@RestController
@RequestMapping("/api/integration")
@RequiredArgsConstructor
@Tag(name = "Integracja urzędów", description = "PULL zgłoszeń i odsyłanie statusu (klucz per urząd)")
public class IntegrationController {

    private final RoutingService routingService;
    private final ComplaintsService complaintsService;
    private final pl.edu.pwr.io.simulator.InboundWebhookService webhookService;
    private final org.springframework.context.ApplicationEventPublisher events;

    /** Nazwa wydziału ustalona przez filtr na podstawie klucza API. */
    private String currentDepartment(HttpServletRequest request) {
        Object dep = request.getAttribute(ApiKeyAuthFilter.ATTR_DEPARTMENT);
        if (dep == null) {
            throw new BusinessException("Brak tożsamości wydziału", HttpStatus.UNAUTHORIZED);
        }
        return dep.toString();
    }

    /**
     * Pobranie zgłoszeń skierowanych do wydziału, do którego należy klucz.
     * Opcjonalny filtr statusu: ?status=ROUTED (tylko nowe/nieobsłużone).
     */
    @GetMapping("/complaints")
    @Operation(summary = "PULL: zgłoszenia wydziału (wg klucza API; opcjonalny filtr statusu)")
    public ResponseEntity<List<ComplaintResponseDto>> getComplaints(
            HttpServletRequest request,
            @RequestParam(required = false) ComplaintStatus status) {

        String department = currentDepartment(request);
        List<Long> ids = routingService.getComplaintIdsForDepartment(department);
        return ResponseEntity.ok(complaintsService.getByIds(ids, status));
    }

    /**
     * Odesłanie zmiany statusu przez urząd (IN_PROGRESS / RESOLVED / ARCHIVED).
     * Urząd może zmienić status tylko zgłoszenia należącego do JEGO wydziału.
     */
    @PatchMapping("/complaints/{id}/status")
    @Operation(summary = "Zmiana statusu zgłoszenia przez urząd (tylko własne zgłoszenia)")
    public ResponseEntity<ComplaintResponseDto> updateStatus(
            HttpServletRequest request,
            @PathVariable Long id,
            @RequestBody IntegrationStatusUpdate body) {

        String department = currentDepartment(request);

        RouteDecision decision = routingService.getDecisionForComplaint(id);
        if (decision == null) {
            throw new BusinessException(
                    "Brak decyzji routingu dla zgłoszenia #" + id, HttpStatus.NOT_FOUND);
        }

        // Kluczowe: urząd może ruszać tylko swoje zgłoszenia
        if (!department.equals(decision.getDepartmentName())) {
            throw new BusinessException(
                    "Zgłoszenie #" + id + " nie należy do Twojego wydziału", HttpStatus.FORBIDDEN);
        }

        ComplaintResponseDto updated = complaintsService.changeStatusByDepartment(
                id,
                body.status(),
                decision.getDepartmentCode(),
                decision.getDepartmentEmail(),
                body.comment());

        return ResponseEntity.ok(updated);
    }

    public record IntegrationStatusUpdate(ComplaintStatus status, String comment) {}

    /**
     * Alias POST /api/integration/status — kanał instytucji PULL (np. ZDiUM).
     * Zgłoszenie w treści żądania (complaintId), status kanoniczny (status)
     * lub WE WŁASNYM FORMACIE instytucji (externalStatus — mapowanie WF-85).
     */
    @PostMapping("/status")
    @Operation(summary = "Zmiana statusu przez instytucję PULL (kanonicznie lub słownikiem zewnętrznym)")
    public ResponseEntity<?> updateStatusAlias(
            HttpServletRequest request,
            @RequestBody IntegrationAliasStatusUpdate body) {

        String department = currentDepartment(request);

        // Status WE WŁASNYM FORMACIE instytucji → pełny przepływ webhooka (mapowanie, walidacja, dziennik)
        if (body.externalStatus() != null && !body.externalStatus().isBlank()) {
            // Filtr identyfikuje wydział po NAZWIE — serwis webhooka oczekuje KODU instytucji
            String institutionCode = pl.edu.pwr.io.InstitutionChannels.byFullName(department)
                    .map(pl.edu.pwr.io.InstitutionChannels.Spec::code)
                    .orElse(department);
            var update = new pl.edu.pwr.io.simulator.InboundWebhookService.ExternalStatusUpdate(
                    body.externalCaseId(),
                    body.complaintId(),
                    body.externalStatus(),
                    body.comment(),
                    body.operatorName());
            var result = webhookService.process(institutionCode, update, "REST_PULL_API");
            return ResponseEntity.status(result.accepted()
                    ? HttpStatus.OK
                    : HttpStatus.UNPROCESSABLE_ENTITY).body(result);
        }

        // Status kanoniczny (IN_PROGRESS / RESOLVED / ARCHIVED)
        if (body.complaintId() == null || body.status() == null) {
            throw new BusinessException("Wymagane pola: complaintId i status (lub externalStatus)", HttpStatus.BAD_REQUEST);
        }
        RouteDecision decision = routingService.getDecisionForComplaint(body.complaintId());
        if (decision == null) {
            throw new BusinessException(
                    "Brak decyzji routingu dla zgłoszenia #" + body.complaintId(), HttpStatus.NOT_FOUND);
        }
        if (!department.equals(decision.getDepartmentName())) {
            throw new BusinessException(
                    "Zgłoszenie #" + body.complaintId() + " nie należy do Twojego wydziału", HttpStatus.FORBIDDEN);
        }
        return ResponseEntity.ok(complaintsService.changeStatusByDepartment(
                body.complaintId(), body.status(),
                decision.getDepartmentCode(), decision.getDepartmentEmail(), body.comment()));
    }

    public record IntegrationAliasStatusUpdate(
            Long complaintId,
            ComplaintStatus status,
            String externalStatus,
            String externalCaseId,
            String operatorName,
            String comment) {}

    /**
     * Alias POST /api/integration/objection — sprzeciw instytucji (WF-40, scenariusz S4)
     * z identyfikacją zgłoszenia w treści żądania.
     */
    @PostMapping("/objection")
    @Operation(summary = "Sprzeciw instytucji wobec samoorganizacji (zgłoszenie w treści)")
    public ResponseEntity<Void> objectionAlias(
            HttpServletRequest request,
            @RequestBody ObjectionAliasRequest body) {

        if (body.complaintId() == null) {
            throw new BusinessException("Wymagane pole: complaintId", HttpStatus.BAD_REQUEST);
        }
        String department = currentDepartment(request);
        events.publishEvent(new pl.edu.pwr.io.events.InitiativeObjectionReceivedEvent(
                body.complaintId(), department, body.reason()));
        return ResponseEntity.accepted().build();
    }

    public record ObjectionAliasRequest(Long complaintId, String reason) {}

    /**
     * Sprzeciw instytucji wobec samoorganizacji dla zgłoszenia (WF-40).
     * Sprzeciw anuluje aktywną inicjatywę i blokuje tworzenie nowych.
     */
    @PostMapping("/complaints/{id}/objection")
    @Operation(summary = "Sprzeciw instytucji wobec samoorganizacji (WF-40)")
    public ResponseEntity<Void> objection(
            HttpServletRequest request,
            @org.springframework.web.bind.annotation.PathVariable Long id,
            @RequestBody ObjectionRequest body) {

        String department = currentDepartment(request);
        events.publishEvent(new pl.edu.pwr.io.events.InitiativeObjectionReceivedEvent(
                id, department, body.reason()));
        return ResponseEntity.accepted().build();
    }

    public record ObjectionRequest(String reason) {
    }
}