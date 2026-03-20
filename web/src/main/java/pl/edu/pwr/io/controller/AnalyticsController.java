package pl.edu.pwr.io.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.AnalyticsService;
import pl.edu.pwr.io.AnalyticsStatDto;
import pl.edu.pwr.io.common.ApiResponse;

import java.util.List;

@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

//    @GetMapping("/stats")
//    public ResponseEntity<ApiResponse<List<AnalyticsStatDto>>> getStats() {
//        return ResponseEntity.ok(
//                ApiResponse.ok(analyticsService.getStats())
//        );
//    }
}

