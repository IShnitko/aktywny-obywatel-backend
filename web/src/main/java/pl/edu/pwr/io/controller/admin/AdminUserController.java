package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.controller.me.AccountDeletionService;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.user.RefreshTokenService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.util.List;
import java.util.Map;

/**
 * Zarządzanie kontami użytkowników przez administratora (WF-24):
 * lista, blokada, rola moderatora i usunięcie konta (kaskadowa anonimizacja
 * RODO — Faza 4). Wszystkie operacje rejestrowane w dzienniku audytu.
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@Tag(name = "Admin – użytkownicy", description = "WF-24: lista, blokada, role i usuwanie kont")
public class AdminUserController {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokens;
    private final AccountDeletionService accountDeletion;
    private final AuditService audit;
    private final CurrentUserResolver currentUser;

    public record UserAdminDto(Long id, String email, String firstName, String lastName,
                               boolean verified, boolean admin, boolean moderator, boolean blocked,
                               boolean anonymized) {}

    public record BlockRequest(boolean blocked) {}

    public record ModeratorRequest(boolean moderator) {}

    @GetMapping
    @Operation(summary = "Lista kont użytkowników (WF-24)")
    public ResponseEntity<List<UserAdminDto>> list() {
        return ResponseEntity.ok(userRepository.findAll().stream()
                .map(u -> new UserAdminDto(u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                        u.isVerified(), u.isAdmin(), u.isModerator(), u.isBlocked(), u.isAnonymized()))
                .toList());
    }

    /** Blokada konta: zablokowany użytkownik nie może się zalogować (DisabledException → 403). */
    @PatchMapping("/{id}/blocked")
    @Operation(summary = "Blokada / odblokowanie konta (WF-24)")
    public ResponseEntity<?> setBlocked(@PathVariable Long id,
                                        @RequestBody BlockRequest request,
                                        HttpServletRequest httpRequest) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Użytkownik nie istnieje"));
        if (user.isAdmin() && request.blocked()) {
            throw new BusinessException("Nie można zablokować konta administratora",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        user.setBlocked(request.blocked());
        userRepository.save(user);
        // Faza 2: ban konta natychmiast odwołuje wszystkie sesje (refresh tokeny)
        if (request.blocked()) {
            refreshTokens.revokeAllForUser(id);
        }
        // Faza 4 (audyt): blokada/odblokowanie konta + odwołanie sesji.
        audit.record(request.blocked() ? AuditAction.USER_BLOCKED : AuditAction.USER_UNBLOCKED,
                currentUser.currentUserIdOrNull(), "ADMIN", "USER", id,
                Map.of("sessionsRevoked", request.blocked()),
                AuditService.hashIp(httpRequest.getRemoteAddr()));
        return ResponseEntity.noContent().build();
    }

    /** Nadanie / odebranie roli moderatora treści (Faza 4) — audytowane. */
    @PatchMapping("/{id}/moderator")
    @Operation(summary = "Nadanie / odebranie roli moderatora (audyt)")
    public ResponseEntity<?> setModerator(@PathVariable Long id,
                                          @RequestBody ModeratorRequest request,
                                          HttpServletRequest httpRequest) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Użytkownik nie istnieje"));
        if (user.isAnonymized()) {
            throw new BusinessException("Konto zostało usunięte (anonimizowane)",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        user.setModerator(request.moderator());
        userRepository.save(user);
        audit.record(request.moderator() ? AuditAction.USER_ROLE_GRANTED : AuditAction.USER_ROLE_REVOKED,
                currentUser.currentUserIdOrNull(), "ADMIN", "USER", id,
                Map.of("role", "MODERATOR"),
                AuditService.hashIp(httpRequest.getRemoteAddr()));
        return ResponseEntity.noContent().build();
    }

    /**
     * Usunięcie konta (Faza 4, RODO art. 17): kaskadowa anonimizacja — przyszłe
     * udziały, sesje, PII; treści pozostają jako „Użytkownik usunięty”. Audytowane.
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie konta użytkownika (WF-24 + RODO art. 17)")
    public ResponseEntity<?> delete(@PathVariable Long id,
                                    HttpServletRequest httpRequest) {
        AccountDeletionService.DeletionResult result = accountDeletion.deleteAccount(
                id, false, currentUser.currentUserIdOrNull(),
                AuditService.hashIp(httpRequest.getRemoteAddr()));
        return ResponseEntity.ok(Map.of(
                "message", "Konto usunięte, dane osobowe zanonimizowane (RODO)",
                "futureParticipationsRemoved", result.futureParticipationsRemoved(),
                "sessionsRevoked", result.sessionsRevoked()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }
}
