package pl.edu.pwr.io.controller;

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
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping
    public ResponseEntity<List<AnalyticsStatDto>> getAll() {
        return ResponseEntity.ok(analyticsService.getAll());
    }

    @GetMapping("/{category}")
    public ResponseEntity<AnalyticsStatDto> getByCategory(@PathVariable String category) {
        return ResponseEntity.ok(analyticsService.getByCategory(category));
    }
}
