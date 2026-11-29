package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Użytkownik w widoku administratora")
public record AdminUserDto(
        @Schema(description = "ID użytkownika", example = "1") Long id,
        @Schema(description = "Adres email", example = "jan.kowalski@example.com") String email,
        @Schema(description = "Data utworzenia konta") Instant createdAt,
        @Schema(description = "Liczba zgłoszeń użytkownika", example = "3") long reports,
        @Schema(description = "Rola: user lub admin", example = "user") String role
) {}
