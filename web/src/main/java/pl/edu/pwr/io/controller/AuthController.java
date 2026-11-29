package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.*;
import pl.edu.pwr.io.config.JwtService;
import pl.edu.pwr.io.common.BusinessException;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Autoryzacja", description = "Rejestracja, logowanie i weryfikacja konta")
public class AuthController {

    private final AuthService authService;
    private final AccountService accountService;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @PostMapping("/register")
    @Operation(
            summary = "Rejestracja nowego użytkownika",
            description = "Tworzy nowe konto użytkownika i zwraca token weryfikacyjny do aktywacji",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Użytkownik zarejestrowany pomyślnie"),
                    @ApiResponse(responseCode = "409", description = "Użytkownik z podanym emailem już istnieje")
            }
    )
    public ResponseEntity<?> register(@RequestBody RegisterUserRequestDto request) {
        log.debug("Register request: {}", request);
        try {
            RegisterUserResponseDto response = authService.register(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (BusinessException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    @Operation(
            summary = "Logowanie użytkownika",
            description = "Uwierzytelnia użytkownika i zwraca token JWT",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Logowanie pomyślne, token JWT zwrócony"),
                    @ApiResponse(responseCode = "401", description = "Nieprawidłowy email lub hasło"),
                    @ApiResponse(responseCode = "403", description = "Konto niezweryfikowane lub zablokowane")
            }
    )
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        log.debug("Login request: {}", request);
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password())
            );

            SecurityContextHolder.getContext().setAuthentication(authentication);

            boolean apiToken = false;
            String jwt = jwtService.generateToken(request.email(), apiToken);

            String role = authentication.getAuthorities().stream()
                    .findFirst()
                    .map(GrantedAuthority::getAuthority)
                    .map(r -> r.replace("ROLE_", ""))
                    .map(String::toLowerCase)
                    .orElse("user");

            LoginResponse response = new LoginResponse(jwt, request.email(), role, apiToken);
            return ResponseEntity.ok(response);
        } catch (DisabledException e) {
            log.warn("User disabled {}", request.email());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Konto zablokowane"));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Błędny email lub hasło"));
        }
    }

    @PostMapping("/verify")
    @Operation(
            summary = "Weryfikacja konta",
            description = "Aktywuje konto użytkownika za pomocą tokena z rejestracji",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Konto zweryfikowane pomyślnie"),
                    @ApiResponse(responseCode = "400", description = "Nieprawidłowy lub wygasły token")
            }
    )
    public ResponseEntity<?> verify(
            @Parameter(description = "Token weryfikacyjny z rejestracji", example = "07a17489-14f5-455b-93dc-0f5e1d387084")
            @RequestParam("token") String token) {
        log.debug("Verify request: {}", token);
        try {
            authService.verify(token);
        } catch (BusinessException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
        }

        return ResponseEntity.ok(Map.of("message", "Konto zweryfikowane"));
    }

    @PostMapping("/request-password-reset")
    @Operation(
            summary = "Żądanie resetu hasła",
            description = "Wysyła na adres email link z jednorazowym tokenem (ważnym 60 minut). "
                    + "Odpowiedź jest zawsze taka sama, niezależnie od istnienia konta.",
            responses = @ApiResponse(responseCode = "200", description = "Żądanie przyjęte")
    )
    public ResponseEntity<?> requestPasswordReset(@RequestBody PasswordResetRequestDto request) {
        accountService.requestPasswordReset(request.email());
        return ResponseEntity.ok(Map.of("message", "Jeśli konto istnieje, wysłano link do resetu hasła"));
    }

    @PostMapping("/confirm-password-reset")
    @Operation(
            summary = "Potwierdzenie resetu hasła",
            description = "Ustawia nowe hasło na podstawie tokena z wiadomości email",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Hasło zmienione"),
                    @ApiResponse(responseCode = "400", description = "Nieprawidłowy token lub zbyt słabe hasło")
            }
    )
    public ResponseEntity<?> confirmPasswordReset(
            @Parameter(description = "Token z wiadomości email") @RequestParam("token") String token,
            @RequestBody PasswordResetConfirmDto request) {
        accountService.confirmPasswordReset(token, request.newPassword());
        return ResponseEntity.ok(Map.of("message", "Hasło zostało zmienione"));
    }

    public record PasswordResetRequestDto(String email) {}

    public record PasswordResetConfirmDto(String newPassword) {}
}