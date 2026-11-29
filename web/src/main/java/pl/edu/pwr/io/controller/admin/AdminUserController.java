package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.AccountPrivacyService;
import pl.edu.pwr.io.AccountService;
import pl.edu.pwr.io.AdminUserDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.User;

import java.util.List;

/** Zarządzanie użytkownikami w panelu administratora (zgodne z frontendowym adminService). */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@Tag(name = "Użytkownicy - Panel Administratora", description = "Lista i usuwanie (anonimizacja) kont")
@SecurityRequirement(name = "bearerAuth")
public class AdminUserController {

    private final AccountService accountService;
    private final AccountPrivacyService accountPrivacyService;
    private final ComplaintsService complaintsService;

    @GetMapping
    @Operation(summary = "Lista użytkowników", description = "Opcjonalny filtr roli: user lub admin")
    public ResponseEntity<List<AdminUserDto>> list(
            @Parameter(description = "Rola: user lub admin") @RequestParam(required = false) String role) {
        List<AdminUserDto> users = accountService.listActiveUsers(role).stream()
                .map(user -> new AdminUserDto(
                        user.getId(),
                        user.getEmail(),
                        user.getCreatedAt(),
                        complaintsService.countByUser(user.getId()),
                        user.isAdmin() ? "admin" : "user"))
                .toList();
        return ResponseEntity.ok(users);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie użytkownika",
            description = "Anonimizuje konto zgodnie z RODO (zgłoszenia pozostają bez powiązania z osobą). "
                    + "Konta administratorów nie mogą być usuwane tą drogą.")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        User user = accountService.getUser(id);
        if (user.isAdmin()) {
            throw new BusinessException("Nie można usunąć konta administratora", HttpStatus.BAD_REQUEST);
        }
        accountPrivacyService.anonymizeByEmail(user.getEmail());
        return ResponseEntity.noContent().build();
    }
}
