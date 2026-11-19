package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.stats.StatsService;

import java.util.List;

/**
 * Otwarte statystyki portalu („Statystyki i Wyniki”): podsumowanie,
 * agregacje per dzielnica i per kategoria — dostępne publicznie.
 */
@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
@Tag(name = "Statystyki", description = "Otwarte statystyki zgłoszeń i wyników pracy portalu")
public class StatsController {

    private final StatsService statsService;

    @GetMapping("/summary")
    @Operation(summary = "Podsumowanie: liczba zgłoszeń wg statusów, pilne, zakończone inicjatywy")
    public ResponseEntity<StatsService.SummaryStat> summary() {
        return ResponseEntity.ok(statsService.summary());
    }

    @GetMapping("/districts")
    @Operation(summary = "Statystyki dzielnic Wrocławia (zgłoszenia, rozwiązane, inicjatywy)")
    public ResponseEntity<List<StatsService.DistrictStat>> districts() {
        return ResponseEntity.ok(statsService.districts());
    }

    @GetMapping("/categories")
    @Operation(summary = "Rozkład zgłoszeń na kategorie z liczbą rozwiązań")
    public ResponseEntity<List<StatsService.CategoryStat>> categories() {
        return ResponseEntity.ok(statsService.categories());
    }
}
