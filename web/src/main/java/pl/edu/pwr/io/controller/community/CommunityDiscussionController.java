package pl.edu.pwr.io.controller.community;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.ComplaintRepository;
import pl.edu.pwr.io.community.ConsultationService;
import pl.edu.pwr.io.community.DiscussionService;
import pl.edu.pwr.io.community.ModerationService;
import pl.edu.pwr.io.community.VoteOption;
import pl.edu.pwr.io.community.MessageDto;
import pl.edu.pwr.io.community.moderation.ContentReport;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import java.util.Map;

/**
 * REST dyskusji i konsultacji zgłoszenia (WF-36, WF-39, WF-42…WF-51, WF-75).
 * Zasoby podrzędne zgłoszenia zgodnie z konwencją API: /api/complaints/{id}/...
 */
@RestController
@RequestMapping("/api/complaints/{complaintId}")
@RequiredArgsConstructor
@Tag(name = "Community – dyskusja i konsultacja")
public class CommunityDiscussionController {

    private final ConsultationService consultationService;
    private final DiscussionService discussionService;
    private final ModerationService moderationService;
    private final pl.edu.pwr.io.community.CommunityQueryService queries;
    private final pl.edu.pwr.io.community.InitiativeService initiativeService;
    private final CurrentUserResolver currentUser;
    private final ComplaintRepository complaints;

    public record VoteRequest(@jakarta.validation.constraints.NotNull VoteOption option) {}

    public record MessageRequest(@NotBlank @Size(max = 1000) String content, Long replyToId) {}

    public record ReportRequest(@NotBlank String reason) {}

    /** Stan kwalifikacji i wyniki głosowania – dostępny także dla gościa (WF-39). */
    @GetMapping("/assessment")
    @Operation(summary = "Stan kwalifikacji problemu wraz z wynikami konsultacji (WF-39)")
    public ResponseEntity<pl.edu.pwr.io.community.CommunityQueryService.QualificationStatusDto> assessment(
            @PathVariable Long complaintId) {
        return ResponseEntity.ok(queries.qualification(complaintId));
    }

    /** Głos w konsultacji; jeden głos na osobę, zmienialny (WF-36). */
    @PostMapping("/assessment/vote")
    @Operation(summary = "Oddanie głosu w konsultacji mieszkańców (WF-36)")
    public ResponseEntity<?> vote(@PathVariable Long complaintId,
                                  @Valid @RequestBody VoteRequest request) {
        consultationService.vote(complaintId, currentUser.requireUserId(), request.option());
        return ResponseEntity.noContent().build();
    }

    /**
     * Ręczne uruchomienie głosowania mieszkańców — także dla zgłoszeń z kategorii
     * wykluczonych polityką (WF-35). Idempotentne; dostępne dla każdego zalogowanego.
     */
    @PostMapping("/assessment/start")
    @Operation(summary = "Ręczne uruchomienie konsultacji mieszkańców (WF-35)")
    public ResponseEntity<?> startAssessment(@PathVariable Long complaintId) {
        currentUser.requireUserId();
        consultationService.startForComplaintForced(toComplaintEvent(complaintId));
        return ResponseEntity.noContent().build();
    }

    private ComplaintCreatedEvent toComplaintEvent(Long complaintId) {
        pl.edu.pwr.io.Complaint complaint = complaints.findById(complaintId)
                .orElseThrow(() -> pl.edu.pwr.io.common.BusinessException.notFound("Nie znaleziono zgłoszenia"));
        String displayName = complaint.getAddress() != null ? complaint.getAddress().getDisplayName() : null;
        return new ComplaintCreatedEvent(
                complaint.getId(),
                complaint.getUserId(),
                complaint.getCategory(),
                displayName,
                complaint.isUrgent()
        );
    }

    /** Lista wiadomości dla zalogowanych (WF-42, WF-45); kursor = id ostatniej wiadomości. */
    @GetMapping("/messages")
    @Operation(summary = "Strona wiadomości dyskusji od najnowszych (WF-42, WF-45)")
    public ResponseEntity<?> messages(@PathVariable Long complaintId,
                                      @RequestParam(required = false) Long before) {
        Long userId = currentUser.currentUserIdOrNull();
        if (userId == null) {
            // Gość widzi wyłącznie liczbę wiadomości (WF-42)
            return ResponseEntity.ok(Map.of("messageCount", discussionService.countVisible(complaintId)));
        }
        return ResponseEntity.ok(discussionService.getPage(complaintId, before));
    }

    /** Publikacja wiadomości (WF-43) – limit 10/min (WNF-29). */
    @PostMapping("/messages")
    @Operation(summary = "Publikacja wiadomości w dyskusji (WF-43, WNF-29)")
    public ResponseEntity<MessageDto> postMessage(@PathVariable Long complaintId,
                                                  @Valid @RequestBody MessageRequest request) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(discussionService.postMessage(complaintId, currentUser.requireUserId(),
                        request.content(), request.replyToId()));
    }

    /** Edycja własnej wiadomości do 15 minut (WF-46). */
    @PatchMapping("/messages/{messageId}")
    @Operation(summary = "Edycja wiadomości w ciągu 15 minut (WF-46)")
    public ResponseEntity<MessageDto> editMessage(@PathVariable Long complaintId,
                                                  @PathVariable Long messageId,
                                                  @Valid @RequestBody MessageRequest request) {
        return ResponseEntity.ok(discussionService.edit(messageId, currentUser.requireUserId(),
                request.content()));
    }

    /** Usunięcie logiczne wiadomości (WF-47). */
    @DeleteMapping("/messages/{messageId}")
    @Operation(summary = "Usunięcie własnej wiadomości (WF-47)")
    public ResponseEntity<MessageDto> deleteMessage(@PathVariable Long complaintId,
                                                    @PathVariable Long messageId) {
        return ResponseEntity.ok(discussionService.delete(messageId, currentUser.requireUserId()));
    }

    /** Przypięcie wiadomości przez organizatora aktywnej inicjatywy lub moderatora/admina (WF-49). */
    @PostMapping("/messages/{messageId}/pin")
    @Operation(summary = "Przypięcie wiadomości (WF-49)")
    public ResponseEntity<?> pin(@PathVariable Long complaintId, @PathVariable Long messageId) {
        Long userId = currentUser.requireUserId();
        if (!initiativeService.organizesActive(complaintId, userId)
                && !currentUser.isModeratorOrAdmin()) {
            throw new pl.edu.pwr.io.common.BusinessException(
                    "Przypinać wiadomości może wyłącznie organizator aktywnej inicjatywy (WF-49)",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        }
        discussionService.pin(messageId, userId, true);
        return ResponseEntity.noContent().build();
    }

    /** Odpięcie przypiętej wiadomości (organizator aktywnej inicjatywy lub moderator/admin). */
    @PostMapping("/messages/{messageId}/unpin")
    @Operation(summary = "Odpięcie przypiętej wiadomości (WF-49)")
    public ResponseEntity<?> unpin(@PathVariable Long complaintId, @PathVariable Long messageId) {
        Long userId = currentUser.requireUserId();
        if (!initiativeService.organizesActive(complaintId, userId)
                && !currentUser.isModeratorOrAdmin()) {
            throw new pl.edu.pwr.io.common.BusinessException(
                    "Odpiąć wiadomość może organizator aktywnej inicjatywy lub moderator",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        }
        discussionService.unpin(messageId);
        return ResponseEntity.noContent().build();
    }

    /** Zgłoszenie wiadomości jako naruszającej zasady (WF-75). */
    @PostMapping("/messages/{messageId}/report")
    @Operation(summary = "Zgłoszenie nadużycia (WF-75)")
    public ResponseEntity<?> reportMessage(@PathVariable Long complaintId,
                                           @PathVariable Long messageId,
                                           @Valid @RequestBody ReportRequest request) {
        moderationService.reportContent(currentUser.requireUserId(),
                pl.edu.pwr.io.community.ReportTarget.MESSAGE, messageId, null, request.reason());
        return ResponseEntity.accepted().build();
    }
}
