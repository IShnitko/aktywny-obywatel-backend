package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane wymagane do rejestracji nowego użytkownika")
public record RegisterUserRequestDto(
        @Schema(description = "Adres email użytkownika", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Numer telefonu", example = "123456789")
        String phoneNumber,
        @Schema(description = "Hasło dostępu", example = "MojeTrudneHaslo123!")
        String password,
        @Schema(description = "Imię", example = "Jan")
        String firstName,
        @Schema(description = "Nazwisko", example = "Kowalski")
        String lastName
) {
}