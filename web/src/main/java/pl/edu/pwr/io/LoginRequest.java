package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane wymagane do logowania")
public record LoginRequest(
        @Schema(description = "Adres email użytkownika", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Hasło", example = "MojeTrudneHaslo123!")
        String password
) { }