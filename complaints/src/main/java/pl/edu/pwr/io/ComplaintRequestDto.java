package pl.edu.pwr.io;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane nowego zgłoszenia")
public record ComplaintRequestDto(
         @Schema(description = "Krótki tytuł zgłoszenia (opcjonalny)", example = "Głęboka dziura w jezdni")
         String title,

         @Valid
         @NotNull(message = "Address is required")
         AddressDto address,

         @NotBlank(message = "Category is required")
         @Schema(description = "Kategoria zgłoszenia", example = "roads")
         String category,

         @NotBlank(message = "Description is required")
         @Schema(description = "Szczegółowy opis problemu", example = "Dziura o głębokości ok. 10cm na prawym pasie.")
         String description,

         @Schema(description = "Czy zgłoszenie jest pilne", example = "false")
         Boolean urgent,

         @Schema(description = "ID autora – wypełniane wyłącznie po stronie serwera na podstawie JWT (WNF-26, OWASP A01)",
                 example = "1", accessMode = Schema.AccessMode.READ_ONLY)
         Long userId
) {
    public ComplaintRequestDto withUserId(Long serverUserId) {
        return new ComplaintRequestDto(title(), address(), category(), description(), urgent(), serverUserId);
    }
}
