package pl.edu.pwr.io.controller.community;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.community.CommunityAdminService;
import pl.edu.pwr.io.community.CommunityQueryService;
import pl.edu.pwr.io.community.InitiativeService;
import pl.edu.pwr.io.community.ModerationService;
import pl.edu.pwr.io.community.SelfOrganizationLevel;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Kolejka moderacyjna i decyzje moderatora (WF-38, WF-41, WF-61, WF-67, WF-69,
 * WF-76…WF-80). Dostęp: rola MODERATOR lub ADMIN (SecurityConfig).
 */
@RestController
@RequestMapping("/api/moderation")
@RequiredArgsConstructor
@Tag(name = "Community – moderacja")
public class CommunityModerationController {

    private final ModerationService moderationService;
    private final InitiativeService initiativeService;
    private final CommunityAdminService adminService;
    private final CommunityQueryService queries;
    private final CurrentUserResolver currentUser;

    public record ResolveRequest(@NotBlank String action, String note) {}

    public record BanRequest(@jakarta.validation.constraints.NotNull Long userId,
                             LocalDateTime until, @NotBlank String reason) {}

    public record QualificationOverrideRequest(@jakarta.validation.constraints.NotNull boolean approved,
                                               @NotBlank String reason) {}

    public record LevelRequest(@jakarta.validation.constraints.NotNull SelfOrganizationLevel level) {}

    public record InitiativeDecisionRequest(@jakarta.validation.constraints.NotNull boolean accept, String reason) {}

    public record MessageActionRequest(@NotBlank String reason) {}

    /** Kolejka zgłoszonych treści (WF-77) — wzbogacona o kontekst wiadomości. */
    @GetMapping("/queue")
    @Operation(summary = "Kolejka zgłoszonych treści (WF-77)")
    public ResponseEntity<?> queue() {
        return ResponseEntity.ok(moderationService.queue());
    }

    /** Bezpośrednie ukrycie wiadomości przez moderatora (WF-76). */
    @PostMapping("/messages/{messageId}/hide")
    @Operation(summary = "Ukryj wiadomość (moderator)")
    public ResponseEntity<?> hideMessage(@PathVariable Long messageId,
                                         @Valid @RequestBody MessageActionRequest request) {
        moderationService.hideMessage(messageId, currentUser.requireUserId(), request.reason());
        return ResponseEntity.noContent().build();
    }

    /** Przywrócenie ukrytej wiadomości przez moderatora (WF-76). */
    @PostMapping("/messages/{messageId}/show")
    @Operation(summary = "Przywróć ukrytą wiadomość (moderator)")
    public ResponseEntity<?> showMessage(@PathVariable Long messageId,
                                         @Valid @RequestBody MessageActionRequest request) {
        moderationService.showMessage(messageId, currentUser.requireUserId(), request.reason());
        return ResponseEntity.noContent().build();
    }

    /** Decyzja: przywróć, ukryj lub usuń treść (WF-77). */
    @PostMapping("/queue/{reportId}/resolve")
    @Operation(summary = "Decyzja moderacyjna (WF-77)")
    public ResponseEntity<?> resolve(@PathVariable Long reportId, @Valid @RequestBody ResolveRequest request) {
        moderationService.resolveReport(reportId, currentUser.requireUserId(),
                request.action(), request.note());
        return ResponseEntity.noContent().build();
    }

    /** Blokada funkcji społecznościowych (WF-78). */
    @PostMapping("/bans")
    @Operation(summary = "Blokada użytkownika na czas lub bezterminowo (WF-78)")
    public ResponseEntity<?> ban(@Valid @RequestBody BanRequest request) {
        moderationService.ban(request.userId(), request.until(), request.reason(), currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bans/{userId}/unban")
    @Operation(summary = "Zdjęcie blokady (WF-78)")
    public ResponseEntity<?> unban(@PathVariable Long userId) {
        moderationService.unban(userId, currentUser.requireUserId(), "Blokada zdjęta przez moderatora");
        return ResponseEntity.noContent().build();
    }

    /** Dziennik działań moderacyjnych (WF-79). */
    @GetMapping("/log")
    @Operation(summary = "Dziennik działań moderacyjnych (WF-79)")
    public ResponseEntity<?> log() {
        return ResponseEntity.ok(moderationService.actionLog());
    }

    /** Akceptacja kwalifikacji dla kategorii warunkowych (WF-38). */
    @PostMapping("/complaints/{complaintId}/qualification/accept")
    @Operation(summary = "Akceptacja kwalifikacji przez moderatora (WF-38)")
    public ResponseEntity<?> acceptQualification(@PathVariable Long complaintId) {
        adminService.acceptQualification(complaintId, currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    /** Ręczna zmiana wyniku z obowiązkowym uzasadnieniem (WF-41). */
    @PostMapping("/complaints/{complaintId}/qualification/override")
    @Operation(summary = "Zmiana wyniku kwalifikacji (WF-41)")
    public ResponseEntity<?> overrideQualification(@PathVariable Long complaintId,
                                                   @Valid @RequestBody QualificationOverrideRequest request) {
        adminService.overrideQualification(complaintId, request.approved(), request.reason(),
                currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    /** Decyzja o poziomie dla kategorii „Pozostałe zgłoszenia” (WF-38). */
    @PostMapping("/complaints/{complaintId}/qualification/level")
    @Operation(summary = "Ustawienie poziomu samoorganizacji zgłoszenia (WF-38)")
    public ResponseEntity<?> decideLevel(@PathVariable Long complaintId,
                                         @Valid @RequestBody LevelRequest request) {
        adminService.decideLevel(complaintId, request.level(), currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    /** Akceptacja lub odmowa dla inicjatywy w stanie PROPONOWANA (tabela 4.2). */
    @PostMapping("/initiatives/{initiativeId}/decision")
    @Operation(summary = "Decyzja moderatora o inicjatywie proponowanej (tabela 4.2)")
    public ResponseEntity<?> initiativeDecision(@PathVariable Long initiativeId,
                                                @Valid @RequestBody InitiativeDecisionRequest request) {
        initiativeService.moderatorDecision(initiativeId, request.accept(), request.reason());
        return ResponseEntity.noContent().build();
    }

    /** Decyzja o raporcie: przyjęcie kończy inicjatywę, odrzucenie ją anuluje (WF-67, WF-69). */
    @PostMapping("/initiatives/{initiativeId}/report/resolve")
    @Operation(summary = "Decyzja o raporcie wspólnej akcji (WF-67, WF-69)")
    public ResponseEntity<?> reportDecision(@PathVariable Long initiativeId,
                                            @Valid @RequestBody InitiativeDecisionRequest request) {
        initiativeService.moderatorResolveReport(initiativeId, request.accept(), request.reason(),
                currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    /** Inicjatywy czekające na decyzję dłużej niż 7 dni (WF-67). */
    @GetMapping("/initiatives/awaiting")
    @Operation(summary = "Inicjatywy bez weryfikacji dłużej niż 7 dni (WF-67)")
    public ResponseEntity<?> awaiting() {
        return ResponseEntity.ok(initiativeService.findAwaitingVerificationOver7Days());
    }

    /** Stan kwalifikacji – do podglądu przy decyzji (WF-39). */
    @GetMapping("/complaints/{complaintId}/qualification")
    @Operation(summary = "Stan kwalifikacji zgłoszenia (WF-39)")
    public ResponseEntity<?> qualification(@PathVariable Long complaintId) {
        return ResponseEntity.ok(queries.qualification(complaintId));
    }
}
