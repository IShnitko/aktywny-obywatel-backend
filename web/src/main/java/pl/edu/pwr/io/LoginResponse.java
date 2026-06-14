package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Odpowiedź po pomyślnym logowaniu")
public record LoginResponse(
        @Schema(description = "Token JWT do autoryzacji", example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJqYW4ua293YWxza2lAZXhhbXBsZS5jb20ifQ.abc123")
        String token,
        @Schema(description = "Email zalogowanego użytkownika", example = "jan.kowalski@example.com")
        String email,
        @Schema(description = "Rola użytkownika", example = "user")
        String role,
        @Schema(description = "Czy token jest tokenem API", example = "false")
        Boolean is_api
) {}