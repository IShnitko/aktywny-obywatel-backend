package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.AnalyticsService;
import pl.edu.pwr.io.AnalyticsStatDto;

import java.util.List;


@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
@Tag(name = "Analityka", description = "Statystyki zgłoszeń według kategorii")
@SecurityRequirement(name = "bearerAuth")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping
    @Operation(
            summary = "Pobranie wszystkich statystyk",
            description = "Zwraca statystyki zgłoszeń pogrupowane według kategorii"
    )
    public ResponseEntity<List<AnalyticsStatDto>> getAll() {
        return ResponseEntity.ok(analyticsService.getAll());
    }

    @GetMapping("/{category}")
    @Operation(
            summary = "Pobranie statystyk dla kategorii",
            description = "Zwraca statystyki zgłoszeń dla wybranej kategorii",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Statystyki znalezione"),
                    @ApiResponse(responseCode = "404", description = "Kategoria nie istnieje")
            }
    )
    public ResponseEntity<AnalyticsStatDto> getByCategory(
            @Parameter(description = "Nazwa kategorii", example = "drogi")
            @PathVariable String category) {
        return ResponseEntity.ok(analyticsService.getByCategory(category));
    }
}
