package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

/** Stan pilności zgłoszenia po operacji potwierdzenia/odwołania przez mieszkańca. */
@Schema(description = "Stan pilności zgłoszenia")
public record UrgentStatusDto(
        @Schema(description = "Czy zgłoszenie jest oznaczone jako pilne")
        boolean urgent,
        @Schema(description = "Liczba potwierdzeń pilności mieszkańców")
        long votes,
        @Schema(description = "Czy bieżący użytkownik potwierdził pilność")
        boolean confirmedByMe
) {
}
