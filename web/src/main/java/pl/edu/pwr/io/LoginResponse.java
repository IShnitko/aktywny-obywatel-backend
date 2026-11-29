package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Odpowiedź po pomyślnym logowaniu (Faza 2): tokeny sesyjne NIE są zwracane
 * w ciele odpowiedzi – trafiają do ciasteczek HttpOnly (AuthCookieService).
 */
@Schema(description = "Odpowiedź po pomyślnym logowaniu (tokeny w ciasteczkach HttpOnly)")
public record LoginResponse(
        @Schema(description = "Email zalogowanego użytkownika", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Rola użytkownika", example = "user")
        String role
) {}
