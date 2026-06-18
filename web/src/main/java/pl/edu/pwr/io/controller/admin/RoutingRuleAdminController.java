package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.RoutingAdminService;
import pl.edu.pwr.io.RoutingRuleDto;

import java.util.List;

/**
 * Konfiguracja routingu: która kategoria trafia do którego wydziału i jakim kanałem.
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

    @GetMapping
    @Operation(summary = "Pobranie reguł routingu")
    public ResponseEntity<List<RoutingRuleDto>> getRules() {
        return ResponseEntity.ok(service.getRules());
    }

    @PutMapping
    @Operation(summary = "Zapis reguł routingu")
    public ResponseEntity<List<RoutingRuleDto>> saveRules(@RequestBody SaveRulesRequest request) {
        return ResponseEntity.ok(service.saveRules(request.rules()));
    }

    public record SaveRulesRequest(List<RoutingRuleDto> rules) {}
}
