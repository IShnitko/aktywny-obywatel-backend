package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.util.List;
import java.util.Map;

/**
 * Zarządzanie kontami użytkowników przez administratora (WF-24):
 * lista, blokada (blokada uniemożliwia logowanie) i usunięcie konta.
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@Tag(name = "Admin – użytkownicy", description = "WF-24: lista, blokada i usuwanie kont")
public class AdminUserController {

    private final UserRepository userRepository;

    public record UserAdminDto(Long id, String email, String firstName, String lastName,
                               boolean verified, boolean admin, boolean moderator, boolean blocked) {}

    public record BlockRequest(boolean blocked) {}

    @GetMapping
    @Operation(summary = "Lista kont użytkowników (WF-24)")
    public ResponseEntity<List<UserAdminDto>> list() {
        return ResponseEntity.ok(userRepository.findAll().stream()
                .map(u -> new UserAdminDto(u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                        u.isVerified(), u.isAdmin(), u.isModerator(), u.isBlocked()))
                .toList());
    }

    /** Blokada konta: zablokowany użytkownik nie może się zalogować (DisabledException → 403). */
    @PatchMapping("/{id}/blocked")
    @Operation(summary = "Blokada / odblokowanie konta (WF-24)")
    public ResponseEntity<?> setBlocked(@PathVariable Long id, @RequestBody BlockRequest request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Użytkownik nie istnieje"));
        if (user.isAdmin() && request.blocked()) {
            throw new BusinessException("Nie można zablokować konta administratora",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        user.setBlocked(request.blocked());
        userRepository.save(user);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie konta użytkownika (WF-24)")
    public ResponseEntity<?> delete(@PathVariable Long id, @RequestParam(required = false) Long adminId) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Użytkownik nie istnieje"));
        if (user.isAdmin()) {
            throw new BusinessException("Nie można usunąć konta administratora",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        userRepository.delete(user);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }
}
