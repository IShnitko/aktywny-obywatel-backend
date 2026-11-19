package pl.edu.pwr.io.controller.community;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.community.CommunityAdminService;
import pl.edu.pwr.io.community.CommunityQueryService;
import pl.edu.pwr.io.community.SelfOrganizationLevel;
import pl.edu.pwr.io.community.CommunityParams;

import java.util.List;
import java.util.Map;

/**
 * Administracja modułem community (WF-34, WF-80…WF-82). Dostęp: rola ADMIN
 * (SecurityConfig /api/admin/**).
 */
@RestController
@RequestMapping("/api/admin/community")
@RequiredArgsConstructor
@Tag(name = "Community – administracja")
public class AdminCommunityController {

    private final CommunityAdminService adminService;
    private final CommunityQueryService queries;
    private final CurrentUserResolver currentUser;

    public record PolicyRequest(@jakarta.validation.constraints.NotNull SelfOrganizationLevel level) {}

    /** Polityki samoorganizacji kategorii (WF-34). */
    @GetMapping("/policies")
    @Operation(summary = "Lista polityk kategorii (WF-34)")
    public ResponseEntity<List<pl.edu.pwr.io.community.PolicyDto>> policies() {
        return ResponseEntity.ok(adminService.listPolicies());
    }

    @PutMapping("/policies/{categoryCode}")
    @Operation(summary = "Ustawienie poziomu samoorganizacji kategorii (WF-34)")
    public ResponseEntity<pl.edu.pwr.io.community.PolicyDto> setPolicy(@PathVariable String categoryCode,
                                                    @Valid @RequestBody PolicyRequest request) {
        return ResponseEntity.ok(adminService.setPolicy(categoryCode, request.level(),
                currentUser.requireUserId()));
    }

    /** Parametry modułu – zmienne bez wdrożenia (WF-81, WNF-46). */
    @GetMapping("/params")
    @Operation(summary = "Parametry modułu (WF-81)")
    public ResponseEntity<CommunityParams> params() {
        return ResponseEntity.ok(adminService.getParams());
    }

    @PutMapping("/params")
    @Operation(summary = "Zmiana parametrów modułu (WF-81)")
    public ResponseEntity<CommunityParams> updateParams(@RequestBody Map<String, String> overrides) {
        return ResponseEntity.ok(adminService.updateParams(overrides, currentUser.requireUserId()));
    }

    /** Statystyki modułu (WF-82). */
    @GetMapping("/stats")
    @Operation(summary = "Statystyki modułu community (WF-82)")
    public ResponseEntity<CommunityQueryService.CommunityStats> stats() {
        return ResponseEntity.ok(queries.stats());
    }
}
