package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Profil użytkownika")
public record UserProfileDto(
        @Schema(description = "ID użytkownika", example = "1")
        Long id,
        @Schema(description = "Adres email", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Imię", example = "Jan")
        String firstName,
        @Schema(description = "Nazwisko", example = "Kowalski")
        String lastName,
        @Schema(description = "Czy użytkownik jest zweryfikowany", example = "true")
        boolean isVerified,
        @Schema(description = "Czy użytkownik jest administratorem", example = "false")
        boolean isAdmin,
        @Schema(description = "Czy użytkownik jest moderatorem treści społecznościowych (WF-80)", example = "false")
        boolean isModerator
) {}
