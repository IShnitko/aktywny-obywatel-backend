package pl.edu.pwr.io;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane nowego zgłoszenia")
public record ComplaintRequestDto(
         @NotBlank(message = "Title is required")
         @Schema(description = "Krótki tytuł zgłoszenia", example = "Głęboka dziura w jezdni")
         String title,
         
         @Valid
         @NotNull(message = "Address is required")
         AddressDto address,
         
         @NotBlank(message = "Category is required")
         @Schema(description = "Kategoria zgłoszenia", example = "drogi")
         String category,
         
         @NotBlank(message = "Description is required")
         @Schema(description = "Szczegółowy opis problemu", example = "Dziura o głębokości ok. 10cm na prawym pasie.")
         String description,
         
         @NotNull(message = "User ID is required")
         @Schema(description = "ID użytkownika zgłaszającego", example = "1")
         Long userId
) {}
