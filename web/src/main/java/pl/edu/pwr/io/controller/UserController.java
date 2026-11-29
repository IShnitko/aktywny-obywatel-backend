package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.AuthService;
import pl.edu.pwr.io.AccountPrivacyService;
import pl.edu.pwr.io.UserProfileDto;

@Slf4j
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "Użytkownicy", description = "Zarządzanie profilem użytkownika")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final AuthService authService;
    private final AccountPrivacyService accountPrivacyService;

    @GetMapping("/profile")
    @Operation(
            summary = "Pobranie profilu użytkownika",
            description = "Zwraca dane aktualnie zalogowanego użytkownika (na podstawie tokenu JWT)",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Profil pobrany pomyślnie"),
                    @ApiResponse(responseCode = "401", description = "Brak autoryzacji"),
                    @ApiResponse(responseCode = "404", description = "Użytkownik nie istnieje")
            }
    )
    public ResponseEntity<UserProfileDto> getProfile() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String email = authentication.getName();
        log.debug("Fetching profile for user: {}", email);
        
        UserProfileDto profile = authService.getUserProfile(email);
        return ResponseEntity.ok(profile);
    }

    @DeleteMapping("/me")
    @Operation(summary = "Anonimizacja danych konta zgodnie z RODO")
    public ResponseEntity<Void> anonymizeAccount() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        accountPrivacyService.anonymizeByEmail(authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
