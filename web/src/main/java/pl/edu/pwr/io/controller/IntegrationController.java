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
}
