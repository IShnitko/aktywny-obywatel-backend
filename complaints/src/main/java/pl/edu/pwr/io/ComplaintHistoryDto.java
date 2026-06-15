package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Wpis z historii zmian statusu zgłoszenia")
public record ComplaintHistoryDto(
        @Schema(description = "Poprzedni status")
        ComplaintStatus oldStatus,
        @Schema(description = "Nowy status")
        ComplaintStatus newStatus,
        @Schema(description = "Źródło zmiany (np. ADMIN, SYSTEM)")
        String source,
        @Schema(description = "Opcjonalny komentarz do zmiany")
        String comment,
        @Schema(description = "Data zmiany")
        LocalDateTime createdAt
) {}
