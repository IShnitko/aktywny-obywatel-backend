package pl.edu.pwr.io.controller.me;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.user.ConsentService;
import pl.edu.pwr.io.user.UserConsent;

import java.util.List;
import java.util.Map;

/**
 * Prawa osoby, której dane dotyczą (RODO, Faza 4): eksport danych osobowych
 * (art. 20), samodzielne usunięcie konta z kaskadową anonimizacją (art. 17)
 * oraz przegląd i zapisywanie wersjonowanych zgód (art. 7).
 */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
@Tag(name = "Moje dane (RODO)", description = "Eksport danych, usuwanie konta i zgody (art. 15–20 RODO)")
public class MeController {

    private final UserDataExportService exportService;
    private final AccountDeletionService deletionService;
    private final ConsentService consentService;
    private final CurrentUserResolver currentUser;
    private final AuditService audit;

    /* ===================== Eksport danych (art. 20) ===================== */

    @GetMapping("/data-export")
    @Operation(summary = "Eksport wszystkich danych użytkownika (RODO art. 20) jako JSON")
    public ResponseEntity<Map<String, Object>> dataExport(HttpServletRequest request) {
        Long userId = currentUser.requireUserId();
        Map<String, Object> export = exportService.exportFor(userId);

        audit.record(AuditAction.USER_DATA_EXPORTED, userId, "USER", "USER", userId,
                Map.of("sections", List.of("profile", "consents", "complaints", "community",
                        "pointsHistory", "rewardRedemptions")),
                AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.ok(export);
    }

    /* ===================== Usunięcie konta (art. 17) ===================== */

    @DeleteMapping
    @Operation(summary = "Samodzielne usunięcie konta (RODO art. 17) — anonimizacja kaskadowa",
            description = "Usuwa przyszłe deklaracje udziału, odwołuje sesje, anonimizuje PII; "
                    + "treści publiczne pozostają jako „Użytkownik usunięty”.")
    public ResponseEntity<?> deleteAccount(HttpServletRequest request) {
        Long userId = currentUser.requireUserId();
        AccountDeletionService.DeletionResult result =
                deletionService.deleteAccount(userId, true, userId,
                        AuditService.hashIp(request.getRemoteAddr()));
        return ResponseEntity.ok(Map.of(
                "message", "Konto zostało usunięte, a dane osobowe zanonimizowane",
                "futureParticipationsRemoved", result.futureParticipationsRemoved(),
                "sessionsRevoked", result.sessionsRevoked()));
    }

    /* ===================== Zgody (art. 7) ===================== */

    @GetMapping("/consents")
    @Operation(summary = "Lista wersjonowanych zgód użytkownika")
    public ResponseEntity<List<Map<String, Object>>> consents() {
        Long userId = currentUser.requireUserId();
        return ResponseEntity.ok(consentService.consentsFor(userId).stream()
                .map(c -> Map.<String, Object>of(
                        "type", c.getConsentType(),
                        "documentVersion", c.getDocumentVersion(),
                        "acceptedAt", String.valueOf(c.getAcceptedAt())))
                .toList());
    }

    public record ConsentRequest(@NotBlank String consentType) {}

    @PostMapping("/consents")
    @Operation(summary = "Zapis zgody na bieżącą wersję dokumentu (idempotentnie)")
    public ResponseEntity<?> accept(@RequestBody ConsentRequest request) {
        Long userId = currentUser.requireUserId();
        try {
            UserConsent consent = consentService.record(userId, request.consentType());
            return ResponseEntity.ok(Map.of(
                    "type", consent.getConsentType(),
                    "documentVersion", consent.getDocumentVersion(),
                    "acceptedAt", String.valueOf(consent.getAcceptedAt())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
