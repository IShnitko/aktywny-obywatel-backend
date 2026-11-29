package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane do aktualizacji profilu użytkownika")
public record UpdateProfileRequestDto(
        @Schema(description = "Adres email (musi być zgodny z aktualnym; zmiana adresu nie jest obsługiwana)", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Imię", example = "Jan")
        String firstName,
        @Schema(description = "Nazwisko", example = "Kowalski")
        String lastName,
        @Schema(description = "Numer telefonu w formacie E.164 (opcjonalny)", example = "+48123456789")
        String phone
) {}
