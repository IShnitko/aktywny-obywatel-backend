package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.config.ApiKeyAuthFilter;
import pl.edu.pwr.io.CategoryDto;
import pl.edu.pwr.io.CategoryService;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintStatus;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.PagedResponseDto;
import pl.edu.pwr.io.RoutingService;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wersjonowany kontrakt PUBLICZNEJ INTEGRACJI dla zewnętrznych portali
 * miejskich / superaplikacji mieszkańca (Faza 5): {@code /api/v1/integration/...}.
 *
 * Wersjonowanie w ścieżce (/v1/) — zasada kompatybilności: zmiany łamiące
 * trafiają do /v2, a /v1 pozostaje stabilny dla podłączonych aplikacji.
 *
 * Uwierzytelnienie: klucz API instytucji w nagłówku X-Api-Key
 * (filtr ApiKeyAuthFilter → ROLE_INTEGRATION; klucz ogranicza widok do zgłoszeń
 * przypisanych danej instytucji — ten sam mechanizm co /api/integration).
 *
 * Zasoby kontraktu (JSON, camelCase, ISO-8601):
 *  - GET /meta         — wersja kontraktu i lista endpointów (discovery),
 *  - GET /reports      — lista zgłoszeń instytucji (filtry: status, q),
 *  - GET /reports/{id} — pełny zasób zgłoszenia ze słownikiem statusów i historią,
 *  - GET /categories   — słownik kategorii (service_code dla Open311 GeoReport v2),
 *  - GET /statuses     — słownik statusów kanonicznych (cykl życia).
 *
 * Dokumentacja: springdoc-openapi — grupa „integration-v1” (/v3/api-docs/integrationV1).
 */
@RestController
@RequestMapping("/api/v1/integration")
@RequiredArgsConstructor
@Tag(name = "Integracja v1 — portale miejskie / superaplikacje",
        description = "Wersjonowany kontrakt /api/v1/integration (Faza 5). "
                + "Uwierzytelnienie: klucz API instytucji w nagłówku X-Api-Key.")
@SecurityRequirement(name = "apiKeyHeader")
public class PublicIntegrationApiController {

    /** Wersja kontraktu — INKREMENT przy zmianie łamiącej (breaking change → /v2). */
    static final String CONTRACT_VERSION = "1.0";

    private final ComplaintsService complaintsService;
    private final CategoryService categoryService;
    private final RoutingService routingService;
    private final jakarta.servlet.http.HttpServletRequest request;

    /* ===================== Discovery ===================== */

    @GetMapping("/meta")
    @Operation(summary = "Metadane kontraktu: wersja API i lista endpointów",
            description = "Discovery dla superaplikacji: wersja kontraktu, lista endpointów, "
                    + "cykl życia statusów i mechanizm idempotencji.")
    @ApiResponse(responseCode = "200", description = "Metadane kontraktu")
    public ResponseEntity<Map<String, Object>> meta() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("contractVersion", CONTRACT_VERSION);
        meta.put("apiPath", "/api/v1/integration");
        meta.put("authentication", "X-Api-Key (klucz API instytucji)");
        meta.put("endpoints", List.of(
                "GET /api/v1/integration/meta",
                "GET /api/v1/integration/reports?status=&q=&page=&size=",
                "GET /api/v1/integration/reports/{id}",
                "GET /api/v1/integration/categories",
                "GET /api/v1/integration/statuses"));
        meta.put("statusLifecycle", List.of("NEW", "ROUTED", "IN_PROGRESS", "RESOLVED", "ARCHIVED"));
        meta.put("idempotency", "Idempotency-Key rozpoznawany we wszystkich kanałach doręczenia (WF-87)");
        meta.put("generatedAt", LocalDateTime.now().toString());
        return ResponseEntity.ok(meta);
    }

    /* ===================== Zasoby zgłoszeń ===================== */

    @GetMapping("/reports")
    @Operation(summary = "Lista zgłoszeń instytucji (wg klucza X-Api-Key)",
            description = "Zgłoszenia przypisane instytucji klucza X-Api-Key. Filtry: status "
                    + "kanoniczny (NEW/ROUTED/IN_PROGRESS/RESOLVED/ARCHIVED), wyszukiwanie q.")
    @ApiResponse(responseCode = "200", description = "Lista zgłoszeń (stronicowana)")
    public ResponseEntity<PagedResponseDto<ComplaintResponseDto>> reports(
            @Parameter(description = "Status kanoniczny", example = "IN_PROGRESS")
            @RequestParam(required = false) ComplaintStatus status,
            @Parameter(description = "Wyszukiwanie w tytule/opisie")
            @RequestParam(required = false) String q,
            @Parameter(description = "Numer strony (0-based)", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Rozmiar strony (max 100)", example = "20")
            @RequestParam(defaultValue = "20") int size) {

        String departmentName = currentIntegrationDepartment();
        List<ComplaintResponseDto> scoped = complaintsService.getByIds(
                routingService.getComplaintIdsForDepartment(departmentName), status);

        // Filtr tekstowy + stronicowanie w pamięci (zasób ograniczony do instytucji klucza)
        String needle = q == null ? null : q.trim().toLowerCase();
        List<ComplaintResponseDto> filtered = scoped.stream()
                .filter(c -> needle == null
                        || (c.title() != null && c.title().toLowerCase().contains(needle))
                        || (c.description() != null && c.description().toLowerCase().contains(needle)))
                .toList();

        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return ResponseEntity.ok(new PagedResponseDto<>(
                filtered.subList(from, to), safePage, safeSize,
                filtered.size(), (filtered.size() + safeSize - 1) / safeSize));
    }

    @GetMapping("/reports/{id}")
    @Operation(summary = "Pełny zasób zgłoszenia (statusy, historia, adres)",
            description = "Pełny zasób ReportResource ze słownikiem statusów kanonicznych "
                    + "cyklu życia i pełną historią zmian ze źródłem (portal / urząd / webhook).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Zasób zgłoszenia"),
            @ApiResponse(responseCode = "404", description = "Zgłoszenie nie istnieje "
                    + "lub nie należy do instytucji klucza API",
                    content = @Content(examples = @ExampleObject(value = "{}")))
    })
    public ResponseEntity<Map<String, Object>> report(@PathVariable Long id) {
        String departmentName = currentIntegrationDepartment();
        ComplaintResponseDto complaint = complaintsService.getById(id);
        if (departmentName != null && complaint.assignedDepartment() != null
                && !complaint.assignedDepartment().equals(departmentName)) {
            // Izolacja danych instytucji: klucz API widzi wyłącznie własne zgłoszenia
            return ResponseEntity.notFound().build();
        }
        Map<String, Object> resource = new LinkedHashMap<>();
        resource.put("contractVersion", CONTRACT_VERSION);
        resource.put("report", complaint);
        resource.put("statusDictionary", statusDictionary());
        return ResponseEntity.ok(resource);
    }

    /* ===================== Słowniki ===================== */

    @GetMapping("/categories")
    @Operation(summary = "Słownik kategorii (service_code dla Open311 GeoReport v2)",
            description = "Kanoniczne kategorie zgłoszeń portalu — odpowiednik service_code "
                    + "w standardzie Open311 (podstawienie w adapterze GeoReport v2).")
    public ResponseEntity<Map<String, Object>> categories() {
        List<CategoryDto> categories = categoryService.getAll();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contractVersion", CONTRACT_VERSION);
        result.put("categories", categories);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/statuses")
    @Operation(summary = "Słownik statusów kanonicznych (cykl życia zgłoszenia)")
    public ResponseEntity<Map<String, Object>> statuses() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contractVersion", CONTRACT_VERSION);
        result.put("statuses", statusDictionary());
        return ResponseEntity.ok(result);
    }

    /* ===================== Pomocnicze ===================== */

    /** Nazwa instytucji z klucza API (atrybut wstawiany przez ApiKeyAuthFilter). */
    private String currentIntegrationDepartment() {
        return String.valueOf(request.getAttribute(ApiKeyAuthFilter.ATTR_DEPARTMENT));
    }

    private static Map<String, String> statusDictionary() {
        Map<String, String> dict = new LinkedHashMap<>();
        dict.put("NEW", "Zgłoszenie przyjęte, oczekuje na routing");
        dict.put("ROUTED", "Skierowane do właściwej instytucji");
        dict.put("IN_PROGRESS", "Instytucja pracuje nad zgłoszeniem");
        dict.put("RESOLVED", "Rozwiązane przez instytucję");
        dict.put("ARCHIVED", "Zarchiwizowane po retencji");
        return dict;
    }
}
