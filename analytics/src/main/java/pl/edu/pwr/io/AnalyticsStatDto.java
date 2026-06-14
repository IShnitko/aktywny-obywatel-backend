package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Statystyki analityczne dla kategorii zgłoszeń")
public record AnalyticsStatDto(
        @Schema(description = "Kategoria zgłoszeń", example = "drogi")
        String category,
        @Schema(description = "Łączna liczba zgłoszeń", example = "42")
        Long totalComplaints,
        @Schema(description = "Liczba zgłoszeń przekierowanych", example = "15")
        Long totalRouted
) {}
