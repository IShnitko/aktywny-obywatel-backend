package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Dane zwrotne zgłoszenia")
public record ComplaintResponseDto(
        @Schema(description = "ID zgłoszenia", example = "1")
        Long id,
        @Schema(description = "Tytuł zgłoszenia", example = "Głęboka dziura w jezdni")
        String title,
        @Schema(description = "Adres zgłoszenia")
        AddressDto address,
        @Schema(description = "Kategoria zgłoszenia", example = "drogi")
        String category,
        @Schema(description = "Szczegółowy opis problemu", example = "Dziura o głębokości ok. 10cm na prawym pasie.")
        String description,
        @Schema(description = "Status zgłoszenia", example = "NEW")
        ComplaintStatus status,
        @Schema(description = "Data utworzenia", example = "2026-06-14T12:00:00")
        LocalDateTime createdAt,
        @Schema(description = "Data ostatniej aktualizacji", example = "2026-06-14T12:00:00")
        LocalDateTime updatedAt,
        @Schema(description = "ID użytkownika")
        Long userId,
        @Schema(description = "Przypisany wydział")
        String assignedDepartment,
        @Schema(description = "Liczba wyświetleń")
        Integer viewCount,
        @Schema(description = "Czy zgłoszenie jest pilne")
        Boolean urgent,
        @Schema(description = "Liczba potwierdzeń pilności przez mieszkańców")
        Long urgentVotes,
        @Schema(description = "ID pierwszego załącznika (jeśli istnieje)")
        Long firstAttachmentId,
        @Schema(description = "Historia zmian statusów")
        java.util.List<ComplaintHistoryDto> history
) {
    public ComplaintResponseDto(Long id, ComplaintStatus status) {
        this(id, null, null, null, null, status, null, null, null, null, 0, false, 0L, null, null);
    }
}
