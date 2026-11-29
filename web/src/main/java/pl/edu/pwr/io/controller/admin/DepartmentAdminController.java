package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.DepartmentDto;
import pl.edu.pwr.io.RoutingAdminService;

import java.util.List;

/**
 * Zarządzanie wydziałami (panel admina).
 * Endpointy zgodne z frontendowym adminService.
 */
@RestController
@RequestMapping("/api/admin/departments")
@RequiredArgsConstructor
@Tag(name = "Wydziały - Panel Administratora", description = "CRUD wydziałów")
@SecurityRequirement(name = "bearerAuth")
public class DepartmentAdminController {

    private final RoutingAdminService service;
    private final pl.edu.pwr.io.common.AuditService audit;
    private final pl.edu.pwr.io.controller.CurrentUserResolver currentUser;
    private final jakarta.servlet.http.HttpServletRequest request;

    @GetMapping
    @Operation(summary = "Lista wydziałów")
    public ResponseEntity<List<DepartmentDto>> getAll() {
        return ResponseEntity.ok(service.getDepartments());
    }

    @PostMapping
    @Operation(summary = "Utworzenie wydziału")
    public ResponseEntity<DepartmentDto> create(@RequestBody DepartmentDto request) {
        DepartmentDto created = service.createDepartment(request);
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_CREATED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", created.id(),
                java.util.Map.of("name", String.valueOf(created.name())),
                pl.edu.pwr.io.common.AuditService.hashIp(this.request.getRemoteAddr()));
        return ResponseEntity.ok(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Aktualizacja wydziału")
    public ResponseEntity<DepartmentDto> update(
            @PathVariable Long id, @RequestBody DepartmentDto request) {
        DepartmentDto updated = service.updateDepartment(id, request);
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_UPDATED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id,
                java.util.Map.of("name", String.valueOf(updated.name())),
                pl.edu.pwr.io.common.AuditService.hashIp(this.request.getRemoteAddr()));
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie wydziału")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDepartment(id);
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_DELETED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id, null,
                pl.edu.pwr.io.common.AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.noContent().build();
    }

    /**
     * Generuje (rotuje) klucz API wydziału. Stary klucz natychmiast traci ważność.
     * Surowy klucz zwracany jest TYLKO w tej odpowiedzi - nie da się go odczytać później.
     */
    @PostMapping("/{id}/api-key")
    @Operation(summary = "Wygenerowanie nowego klucza API urzędu (rotacja)")
    public ResponseEntity<ApiKeyResponse> generateApiKey(@PathVariable Long id) {
        String key = service.generateApiKey(id);
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_API_KEY_GENERATED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id,
                java.util.Map.of("reason", "ROTATION"),   // surowy klucz NIGDY nie trafia do audytu
                pl.edu.pwr.io.common.AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.ok(new ApiKeyResponse(key,
                "Zapisz ten klucz teraz - nie będzie można go ponownie wyświetlić. Stary klucz przestał działać."));
    }

    public record ApiKeyResponse(String apiKey, String warning) {}

    /**
     * Faza 2: zapis szyfrowanych danych uwierzytelniających WYCHODZĄCYCH instytucji
     * (AES-256-GCM, klucz z env z wersją dla rotacji). Sekret NIGDY nie jest
     * zwracany w żadnym DTO – tylko przyjmowany i odszyfrowywany na chwilę przy PUSH.
     */
    public record CredentialsRequest(String secret) {}

    @PostMapping("/{id}/credentials")
    @Operation(summary = "Zapis zaszyfrowanych danych uwierzytelniających wychodzących instytucji (Faza 2)")
    public ResponseEntity<?> setOutboundCredentials(@PathVariable Long id,
                                                    @RequestBody CredentialsRequest request) {
        service.setOutboundCredentials(id, request.secret());
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_CREDENTIALS_SET,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id, null,
                pl.edu.pwr.io.common.AuditService.hashIp(this.request.getRemoteAddr()));
        return ResponseEntity.ok(java.util.Map.of(
                "message", "Dane uwierzytelniające zapisane (zaszyfrowane AES-256-GCM)",
                "secret", "****"));
    }

    @DeleteMapping("/{id}/credentials")
    @Operation(summary = "Usunięcie danych uwierzytelniających instytucji (powrót na globalny klucz)")
    public ResponseEntity<Void> clearOutboundCredentials(@PathVariable Long id) {
        service.clearOutboundCredentials(id);
        audit.record(pl.edu.pwr.io.common.AuditAction.DEPARTMENT_CREDENTIALS_CLEARED,
                currentUser.currentUserIdOrNull(), "ADMIN", "DEPARTMENT", id, null,
                pl.edu.pwr.io.common.AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.noContent().build();
    }
}
