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

    @GetMapping
    @Operation(summary = "Lista wydziałów")
    public ResponseEntity<List<DepartmentDto>> getAll() {
        return ResponseEntity.ok(service.getDepartments());
    }

    @PostMapping
    @Operation(summary = "Utworzenie wydziału")
    public ResponseEntity<DepartmentDto> create(@RequestBody DepartmentDto request) {
        return ResponseEntity.ok(service.createDepartment(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Aktualizacja wydziału")
    public ResponseEntity<DepartmentDto> update(
            @PathVariable Long id, @RequestBody DepartmentDto request) {
        return ResponseEntity.ok(service.updateDepartment(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie wydziału")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDepartment(id);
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
        return ResponseEntity.ok(new ApiKeyResponse(key,
                "Zapisz ten klucz teraz - nie będzie można go ponownie wyświetlić. Stary klucz przestał działać."));
    }

    public record ApiKeyResponse(String apiKey, String warning) {}
}
