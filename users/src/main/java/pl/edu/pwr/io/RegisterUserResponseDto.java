package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Odpowiedź po rejestracji użytkownika")
public record RegisterUserResponseDto(
        @Schema(description = "ID nowo utworzonego użytkownika", example = "1")
        Long userId,
        @Schema(description = "Token weryfikacyjny do aktywacji konta", example = "07a17489-14f5-455b-93dc-0f5e1d387084")
        String verificationToken
) {
}