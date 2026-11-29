package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.user.RefreshTokenService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.config.AuthCookieService;
import pl.edu.pwr.io.config.JwtService;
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
import pl.edu.pwr.io.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;

/**
 * Autoryzacja (Faza 2): sesja w ciasteczkach HttpOnly zamiast JWT w localStorage.
 * Login wystawia krótki access token (15 min) + refresh token z rotacją;
 * /refresh rotuje token (reuse → unieważnienie rodziny), /logout odwołuje token.
 * Ciało odpowiedzi NIE zawiera tokenów – te trafiają wyłącznie do ciasteczek.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Autoryzacja", description = "Rejestracja, logowanie, rotacja sesji i weryfikacja konta")
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokens;
    private final AuthCookieService cookies;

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
        log.debug("Register request: {}", request.email());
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
            description = "Uwierzytelnia użytkownika i wystawia sesję w ciasteczkach HttpOnly "
                    + "(access 15 min + refresh z rotacją); tokeny nie są zwracane w ciele odpowiedzi",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Logowanie pomyślne"),
                    @ApiResponse(responseCode = "401", description = "Nieprawidłowy email lub hasło"),
                    @ApiResponse(responseCode = "403", description = "Konto niezweryfikowane lub zablokowane")
            }
    )
    public ResponseEntity<?> login(@RequestBody LoginRequest request,
                                   HttpServletRequest httpRequest,
                                   HttpServletResponse httpResponse) {
        log.debug("Login request: {}", request.email());
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password())
            );

            SecurityContextHolder.getContext().setAuthentication(authentication);
            return ResponseEntity.ok(sessionResponse(authentication, request.email(), httpRequest, httpResponse));
        } catch (DisabledException e) {
            // Konto nieaktywne: rozróżniamy blokadę (WF-24) od braku weryfikacji e-mail (WNF-41)
            String reason = userRepository.findByEmail(request.email())
                    .map(u -> u.isBlocked() ? "Konto zablokowane przez administratora"
                            : (!u.isVerified()
                                    ? "Konto niezweryfikowane – sprawdź skrzynkę e-mail i kliknij link aktywacyjny"
                                    : "Konto nieaktywne"))
                    .orElse("Konto nieaktywne");
            log.warn("Login denied for {}: {}", request.email(), reason);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", reason));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Błędny email lub hasło"));
        }
    }

    /**
     * Rotacja sesji (Faza 2): wymiana refresh tokena na nowy + świeży access token.
     * Ponowne użycie odwołanego tokena unieważnia całą rodzinę → 401.
     */
    @PostMapping("/refresh")
    @Operation(
            summary = "Rotacja sesji",
            description = "Wymienia refresh token (z ciasteczka) na nową parę tokenów w ciasteczkach",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Sesja odnowiona"),
                    @ApiResponse(responseCode = "401", description = "Brak/ nieważny refresh token lub zablokowane konto")
            }
    )
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = AuthCookieService.cookieValue(request, AuthCookieService.REFRESH_COOKIE);
        if (rawRefresh == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Brak sesji do odnowienia"));
        }

        RefreshTokenService.RotationResult result =
                refreshTokens.rotate(rawRefresh, request.getHeader("User-Agent"), RefreshTokenService.hashIp(request.getRemoteAddr()));
        if (!result.success()) {
            cookies.clearSessionCookies(response);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sesja unieważniona"));
        }

        User user = userRepository.findById(result.userId()).orElse(null);
        if (user == null || user.isBlocked()) {
            refreshTokens.revokeAllForUser(result.userId());
            cookies.clearSessionCookies(response);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Konto niedostępne"));
        }

        String accessToken = jwtService.generateToken(user.getEmail(), false);
        cookies.setSessionCookies(response, accessToken, result.issued().rawToken());
        return ResponseEntity.ok(new LoginResponse(user.getEmail(), roleOf(user)));
    }

    /** Logout (Faza 2): odwołanie refresh tokena + wyczyszczenie ciasteczek. */
    @PostMapping("/logout")
    @Operation(summary = "Wylogowanie", description = "Odwołuje refresh token i czyści ciasteczka sesyjne")
    public ResponseEntity<?> logout(HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = AuthCookieService.cookieValue(request, AuthCookieService.REFRESH_COOKIE);
        if (rawRefresh != null) {
            refreshTokens.revoke(rawRefresh);
        }
        cookies.clearSessionCookies(response);
        return ResponseEntity.ok(Map.of("message", "Wylogowano"));
    }

    private LoginResponse sessionResponse(Authentication authentication, String email,
                                          HttpServletRequest request, HttpServletResponse response) {
        User user = userRepository.findByEmail(email).orElse(null);
        String accessToken = jwtService.generateToken(email, false);
        RefreshTokenService.IssuedToken issued = refreshTokens.issue(
                user != null ? user.getId() : null,
                request.getHeader("User-Agent"),
                RefreshTokenService.hashIp(request.getRemoteAddr()));
        cookies.setSessionCookies(response, accessToken, issued.rawToken());

        String role = user != null ? roleOf(user) : "user";
        return new LoginResponse(email, role);
    }

    private String roleOf(User user) {
        if (user.isAdmin()) {
            return "admin";
        }
        if (user.isModerator()) {
            return "moderator";
        }
        return "user";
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
}
