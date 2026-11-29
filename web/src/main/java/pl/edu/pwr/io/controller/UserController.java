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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.edu.pwr.io.AccountService;
import pl.edu.pwr.io.NotificationPreferencesDto;
import pl.edu.pwr.io.UpdateProfileRequestDto;
import java.util.Map;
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
    private final AccountService accountService;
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

    @DeleteMapping({"/me", "/account"})
    @Operation(summary = "Anonimizacja danych konta zgodnie z RODO",
            description = "Dostępne pod /api/users/account (używane przez frontend) oraz /api/users/me")
    public ResponseEntity<Void> anonymizeAccount() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        accountPrivacyService.anonymizeByEmail(authentication.getName());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/profile")
    @Operation(
            summary = "Aktualizacja profilu użytkownika",
            description = "Zmienia imię, nazwisko i numer telefonu. Zmiana adresu email nie jest obsługiwana.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Profil zaktualizowany"),
                    @ApiResponse(responseCode = "400", description = "Nieprawidłowe dane"),
                    @ApiResponse(responseCode = "409", description = "Numer telefonu jest już zajęty")
            }
    )
    public ResponseEntity<UserProfileDto> updateProfile(@RequestBody UpdateProfileRequestDto request) {
        return ResponseEntity.ok(accountService.updateProfile(currentEmail(), request));
    }

    @PutMapping("/password")
    @Operation(
            summary = "Zmiana hasła",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Hasło zmienione"),
                    @ApiResponse(responseCode = "400", description = "Błędne aktualne hasło lub zbyt słabe nowe hasło")
            }
    )
    public ResponseEntity<Map<String, String>> changePassword(@RequestBody ChangePasswordRequestDto request) {
        accountService.changePassword(currentEmail(), request.currentPassword(), request.newPassword());
        return ResponseEntity.ok(Map.of("message", "Hasło zostało zmienione"));
    }

    @GetMapping("/notifications")
    @Operation(summary = "Pobranie preferencji powiadomień")
    public ResponseEntity<NotificationPreferencesDto> getNotifications() {
        return ResponseEntity.ok(accountService.getNotificationPreferences(currentEmail()));
    }

    @PutMapping("/notifications")
    @Operation(summary = "Aktualizacja preferencji powiadomień")
    public ResponseEntity<NotificationPreferencesDto> updateNotifications(
            @RequestBody NotificationPreferencesDto request) {
        return ResponseEntity.ok(accountService.updateNotificationPreferences(currentEmail(), request));
    }

    private String currentEmail() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    public record ChangePasswordRequestDto(String currentPassword, String newPassword) {}
}
