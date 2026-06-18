package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

import java.util.List;

/**
 * Panel urzędu: pobieranie zgłoszeń skierowanych do danego działu
 * oraz potwierdzanie / zmiana ich statusu.
 * Dostęp wymaga roli ADMIN (reguła /api/admin/** w SecurityConfig).
 */
@RestController
@RequestMapping("/api/admin/routing")
@RequiredArgsConstructor
@Tag(name = "Routing - Panel Urzędu", description = "Zgłoszenia per urząd i potwierdzanie")
@SecurityRequirement(name = "bearerAuth")
public class RoutingController {

    private final RoutingService routingService;
    private final ComplaintsService complaintsService;

    /**
     * Zgłoszenia skierowane do urzędu o danym kodzie działu.
     * Opcjonalny filtr statusu: ?status=ROUTED
     */
    @GetMapping("/departments/{departmentCode}/complaints")
    @Operation(summary = "Pobranie zgłoszeń skierowanych do danego urzędu")
    public ResponseEntity<List<ComplaintResponseDto>> getForDepartment(
            @PathVariable String departmentCode,
            @RequestParam(required = false) ComplaintStatus status) {

        List<Long> ids = routingService.getComplaintIdsForDepartment(departmentCode);
        return ResponseEntity.ok(complaintsService.getByIds(ids, status));
    }

    /**
     * Potwierdzenie / zmiana statusu zgłoszenia przez urząd.
     * PATCH /api/admin/routing/complaints/{complaintId}/status
     * body: { "status": "RESOLVED", "comment": "Naprawiono" }
     */
    @PatchMapping("/complaints/{complaintId}/status")
    @Operation(summary = "Potwierdzenie / zmiana statusu zgłoszenia przez urząd")
    public ResponseEntity<ComplaintResponseDto> changeStatus(
            @PathVariable Long complaintId,
            @RequestBody DepartmentStatusUpdateRequest request) {

        RouteDecision decision = routingService.getDecisionForComplaint(complaintId);
        if (decision == null) {
            throw new BusinessException(
                    "Brak decyzji routingu dla zgłoszenia #" + complaintId, HttpStatus.NOT_FOUND);
        }

        ComplaintResponseDto updated = complaintsService.changeStatusByDepartment(
                complaintId,
                request.status(),
                decision.getDepartmentCode(),
                decision.getDepartmentEmail(),
                request.comment());

        return ResponseEntity.ok(updated);
    }

    public record DepartmentStatusUpdateRequest(ComplaintStatus status, String comment) {}
}
