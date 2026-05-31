package pl.edu.pwr.io.controller;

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
import pl.edu.pwr.io.common.ApiResponse;
import pl.edu.pwr.io.common.BusinessException;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<RegisterUserResponseDto>> register(@RequestBody RegisterUserRequestDto request) {
        log.debug("Register request: {}", request);
        try {
            RegisterUserResponseDto response = authService.register(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(response));
        } catch (BusinessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiResponse.error(e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@RequestBody LoginRequest request) {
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
            return ResponseEntity.ok(ApiResponse.ok(response));
        } catch (DisabledException e) {
            log.warn("User disabled {}", request.email());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Konto zablokowane"));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.error("Błędny email lub hasło"));
        }
    }

    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<String>> verify(@RequestParam("token") String token) {
        log.debug("Verify request: {}", token);
        try {
            authService.verify(token);
        } catch (BusinessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiResponse.error(e.getMessage()));
        }

        return ResponseEntity.ok(ApiResponse.ok("Konto zweryfikowane"));
    }
}