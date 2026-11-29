package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.RoutingAdminService;
import pl.edu.pwr.io.RoutingRuleDto;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.controller.CurrentUserResolver;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Konfiguracja routingu: która kategoria trafia do którego wydziału i jakim kanałem.
 * Zmiana reguł wpływa na przekierowania zgłoszeń — rejestrowana w dzienniku audytu.
 * Endpointy zgodne z frontendowym adminService:
 *   GET /api/admin/routing            -> lista reguł
 *   PUT /api/admin/routing  { rules } -> zapis reguł
 */
@RestController
@RequestMapping("/api/admin/routing")
@RequiredArgsConstructor
@Tag(name = "Routing - Panel Administratora", description = "Reguły kategoria -> wydział")
@SecurityRequirement(name = "bearerAuth")
public class RoutingRuleAdminController {

    private final RoutingAdminService service;
    private final AuditService audit;
    private final CurrentUserResolver currentUser;

    @GetMapping
    @Operation(summary = "Pobranie reguł routingu")
    public ResponseEntity<List<RoutingRuleDto>> getRules() {
        return ResponseEntity.ok(service.getRules());
    }

    @PutMapping
    @Operation(summary = "Zapis reguł routingu (audytowany — wpływa na przekierowania)")
    public ResponseEntity<List<RoutingRuleDto>> saveRules(@RequestBody SaveRulesRequest request,
                                                          HttpServletRequest httpRequest) {
        List<RoutingRuleDto> saved = service.saveRules(request.rules());
        audit.record(AuditAction.ROUTING_RULES_UPDATED,
                currentUser.currentUserIdOrNull(), "ADMIN", "ROUTING_RULE",
                Map.of(
                        "rulesCount", saved.size(),
                        "categories", String.join(", ", saved.stream()
                                .map(RoutingRuleDto::category)
                                .collect(Collectors.toList()))),
                AuditService.hashIp(httpRequest.getRemoteAddr()));
        return ResponseEntity.ok(saved);
    }

    public record SaveRulesRequest(List<RoutingRuleDto> rules) {}
}
