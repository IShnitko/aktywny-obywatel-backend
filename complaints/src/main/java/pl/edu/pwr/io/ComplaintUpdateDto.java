package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane do aktualizacji zgłoszenia przez administratora")
public record ComplaintUpdateDto(
        @Schema(description = "Tytuł zgłoszenia", example = "Głęboka dziura w jezdni")
        String title,
        @Schema(description = "Szczegółowy opis problemu", example = "Dziura o głębokości ok. 10cm na prawym pasie.")
        String description,
        @Schema(description = "Kategoria zgłoszenia", example = "drogi")
        String category,
        @Schema(description = "Nowy status zgłoszenia", example = "ARCHIVED")
        ComplaintStatus status,
        @Schema(description = "Komentarz (powód zmiany statusu)", example = "Zgłoszenie niezasadne")
        String comment,
        @Schema(description = "Docelowy wydział w przypadku ręcznego przekierowania", example = "Wydział Dróg i Utrzymania Miasta")
        String department
) {
}
