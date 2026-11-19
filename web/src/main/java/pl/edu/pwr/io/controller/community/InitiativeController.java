package pl.edu.pwr.io.controller.community;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.community.CommunityQueryService;
import pl.edu.pwr.io.community.InitiativeService;
import pl.edu.pwr.io.community.ParticipationAnswer;
import pl.edu.pwr.io.community.UserDirectory;

import java.time.LocalDateTime;
import java.util.List;

/**
 * REST inicjatyw i ankiety udziału (WF-52…WF-64, WF-73, WF-74).
 * Dokładne miejsce zbiórki i lista uczestników tylko dla zalogowanych (WNF-33).
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Community – inicjatywy")
public class InitiativeController {

    private final InitiativeService initiativeService;
    private final CommunityQueryService queries;
    private final CurrentUserResolver currentUser;
    private final UserDirectory users;

    public record CreateInitiativeRequest(
            @NotBlank String title,
            @NotBlank @jakarta.validation.constraints.Size(max = 2000) String description,
            /** ISO-8601 z offsetem (np. 2026-06-20T10:00:00Z) – konwertowane do Europe/Warsaw (WNF-40). */
            @NotNull java.time.OffsetDateTime startsAt,
            Integer durationMinutes,
            Double lat, Double lon,
            @NotBlank String meetingPlace,
            Integer minParticipants,
            Integer maxParticipants) {}

    public record DeclarationRequest(@NotNull ParticipationAnswer answer) {}

    public record RescheduleRequest(@NotNull java.time.OffsetDateTime startsAt, String meetingPlace,
                                    Double lat, Double lon) {}

    public record CancelRequest(String reason) {}

    public record ReportRequest(@NotBlank @jakarta.validation.constraints.Size(max = 2000) String description,
                                int actualParticipants,
                                @NotNull List<String> photoKeys) {}

    public record VerifyRequest(@NotNull boolean confirms) {}

    public record ResourceRequest(@NotBlank String name, int quantity) {}

    public record PledgeRequest(int quantity) {}

    /** Inicjatywy zgłoszenia (WF-53: co najwyżej jedna aktywna). */
    @GetMapping("/api/complaints/{complaintId}/initiatives")
    @Operation(summary = "Inicjatywy zgłoszenia (WF-52)")
    public ResponseEntity<?> forComplaint(@PathVariable Long complaintId) {
        Long userId = currentUser.currentUserIdOrNull();
        List<pl.edu.pwr.io.community.InitiativeView> all = initiativeService.forComplaint(complaintId);
        return ResponseEntity.ok(all.stream().map(i -> toView(i, userId)).toList());
    }

    /** Utworzenie inicjatywy (WF-52…WF-54, WNF-29: max 3/tydzień). */
    @PostMapping("/api/complaints/{complaintId}/initiatives")
    @Operation(summary = "Utworzenie inicjatywy dla zakwalifikowanego zgłoszenia (WF-52)")
    public ResponseEntity<?> create(@PathVariable Long complaintId,
                                    @Valid @RequestBody CreateInitiativeRequest request) {
        pl.edu.pwr.io.community.InitiativeView saved = initiativeService.create(complaintId,
                currentUser.requireUserId(),
                request.title(), request.description(), toWarsaw(request.startsAt()), request.durationMinutes(),
                request.lat(), request.lon(), request.meetingPlace(),
                request.minParticipants(), request.maxParticipants());
        return ResponseEntity.status(HttpStatus.CREATED).body(toView(saved, currentUser.currentUserIdOrNull()));
    }

    /** Szczegóły inicjatywy + wyniki ankiety (WF-57); pełne dane dla zalogowanych (WNF-33). */
    @GetMapping("/api/initiatives/{id}")
    @Operation(summary = "Szczegóły inicjatywy i wyniki ankiety udziału (WF-57)")
    public ResponseEntity<?> get(@PathVariable Long id) {
        Long userId = currentUser.currentUserIdOrNull();
        if (userId == null) {
            throw new pl.edu.pwr.io.common.BusinessException(
                    "Dokładne miejsce zbiórki i lista uczestników są dostępne po zalogowaniu (WNF-33)",
                    HttpStatus.UNAUTHORIZED);
        }
        pl.edu.pwr.io.community.InitiativeView initiative = initiativeService.getPublic(id);
        return ResponseEntity.ok(new InitiativeDetailDto(
                toView(initiative, userId),
                queries.participationSummary(id, true)));
    }

    /** Akceptacja zasad bezpieczeństwa przed pierwszą deklaracją (WF-55). */
    @PostMapping("/api/me/safety-acceptance")
    @Operation(summary = "Akceptacja zasad bezpieczeństwa i dobrowolności (WF-55)")
    public ResponseEntity<?> acceptSafetyRules() {
        initiativeService.acceptSafetyRules(currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/me/safety-acceptance")
    @Operation(summary = "Status akceptacji zasad bezpieczeństwa (WF-55)")
    public ResponseEntity<?> safetyStatus() {
        return ResponseEntity.ok(initiativeService.hasAcceptedSafetyRules(currentUser.requireUserId()));
    }

    /** Deklaracja udziału (WF-56) z listą rezerwową (WF-59). */
    @PostMapping("/api/initiatives/{id}/declaration")
    @Operation(summary = "Deklaracja udziału: biorę udział / być może / nie (WF-56)")
    public ResponseEntity<?> declare(@PathVariable Long id,
                                     @Valid @RequestBody DeclarationRequest request) {
        initiativeService.declare(id, currentUser.requireUserId(), request.answer());
        return ResponseEntity.ok(queries.participationSummary(id, true));
    }

    /** Zmiana terminu lub miejsca przez organizatora (WF-60). */
    @PatchMapping("/api/initiatives/{id}")
    @Operation(summary = "Zmiana terminu lub miejsca inicjatywy (WF-60)")
    public ResponseEntity<?> reschedule(@PathVariable Long id,
                                        @Valid @RequestBody RescheduleRequest request) {
        initiativeService.reschedule(id, currentUser.requireUserId(), toWarsaw(request.startsAt()),
                request.meetingPlace(), request.lat(), request.lon(), currentUser.isModeratorOrAdmin());
        return ResponseEntity.noContent().build();
    }

    /** Anulowanie z podaniem przyczyny (WF-61). */
    @PostMapping("/api/initiatives/{id}/cancel")
    @Operation(summary = "Anulowanie inicjatywy (WF-61)")
    public ResponseEntity<?> cancel(@PathVariable Long id, @RequestBody CancelRequest request) {
        initiativeService.cancel(id, currentUser.requireUserId(),
                request == null ? null : request.reason(), currentUser.isModeratorOrAdmin());
        return ResponseEntity.noContent().build();
    }

    /** Rozpoczęcie akcji najwcześniej 1 h przed terminem (WF-65). */
    @PostMapping("/api/initiatives/{id}/start")
    @Operation(summary = "Rozpoczęcie inicjatywy (WF-65)")
    public ResponseEntity<?> start(@PathVariable Long id) {
        initiativeService.start(id, currentUser.requireUserId());
        return ResponseEntity.noContent().build();
    }

    /** Raport końcowy: opis, liczba uczestników, 1–5 zdjęć (WF-66). */
    @PostMapping("/api/initiatives/{id}/report")
    @Operation(summary = "Raport zakończenia wspólnej akcji (WF-66)")
    public ResponseEntity<?> report(@PathVariable Long id, @Valid @RequestBody ReportRequest request) {
        initiativeService.submitReport(id, currentUser.requireUserId(), request.description(),
                request.actualParticipants(), request.photoKeys());
        return ResponseEntity.accepted().build();
    }

    /** Potwierdzenie lub kwestionowanie wyniku (WF-67, WF-69). */
    @PostMapping("/api/initiatives/{id}/report/verify")
    @Operation(summary = "Potwierdzenie wykonania prac (WF-67)")
    public ResponseEntity<?> verify(@PathVariable Long id, @Valid @RequestBody VerifyRequest request) {
        initiativeService.verify(id, currentUser.requireUserId(), request.confirms());
        return ResponseEntity.noContent().build();
    }

    /** Zasoby i deklaracje „co przyniosę” (WF-63). */
    @PostMapping("/api/initiatives/{id}/resources")
    @Operation(summary = "Dodanie potrzebnego zasobu (WF-63)")
    public ResponseEntity<?> addResource(@PathVariable Long id, @Valid @RequestBody ResourceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(initiativeService.addResource(id, currentUser.requireUserId(),
                        request.name(), request.quantity()));
    }

    @PostMapping("/api/initiatives/{id}/resources/{resourceId}/pledge")
    @Operation(summary = "Deklaracja zasobu, który uczestnik przyniesie (WF-63)")
    public ResponseEntity<?> pledge(@PathVariable Long id, @PathVariable Long resourceId,
                                    @Valid @RequestBody PledgeRequest request) {
        initiativeService.pledge(resourceId, currentUser.requireUserId(), request.quantity());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/initiatives/{id}/resources")
    @Operation(summary = "Lista zasobów i deklaracji (WF-63)")
    public ResponseEntity<?> resources(@PathVariable Long id) {
        return ResponseEntity.ok(initiativeService.resourcesWithPledges(id));
    }

    /** Eksport terminu do kalendarza iCalendar (WF-64). */
    @GetMapping(value = "/api/initiatives/{id}/calendar.ics", produces = "text/calendar;charset=UTF-8")
    @Operation(summary = "Eksport do kalendarza iCalendar (WF-64)")
    public ResponseEntity<String> calendar(@PathVariable Long id) {
        return ResponseEntity.ok(initiativeService.calendarFor(id));
    }

    /** Wyszukiwanie nadchodzących inicjatyw w promieniu (WF-73). */
    @GetMapping("/api/initiatives/upcoming")
    @Operation(summary = "Nadchodzące inicjatywy w zadanym promieniu (WF-73)")
    public ResponseEntity<?> upcoming(@RequestParam double lat, @RequestParam double lon,
                                      @RequestParam(defaultValue = "5") double radiusKm) {
        return ResponseEntity.ok(queries.upcomingWithinRadius(lat, lon, radiusKm));
    }

    /** „Moje inicjatywy” (WF-74). */
    @GetMapping("/api/me/initiatives")
    @Operation(summary = "Inicjatywy organizowane i z deklaracją udziału (WF-74)")
    public ResponseEntity<?> my() {
        Long userId = currentUser.requireUserId();
        CommunityQueryService.MyInitiatives mine = queries.myInitiatives(userId);
        return ResponseEntity.ok(new MyInitiativesDto(mine.organized(), mine.participated()));
    }

    /** Filtry mapy: zakwalifikowane / z aktywną inicjatywą (WF-72). */
    @GetMapping("/api/community/map")
    @Operation(summary = "ID zgłoszeń dla filtrów mapy (WF-72)")
    public ResponseEntity<?> mapFilter(@RequestParam String filter) {
        return ResponseEntity.ok(queries.complaintIdsForMapFilter(filter));
    }

    /** ISO-8601 z dowolnym offsetem → czas lokalny Europe/Warsaw (WNF-40). */
    private LocalDateTime toWarsaw(java.time.OffsetDateTime when) {
        return when.atZoneSameInstant(java.time.ZoneId.of("Europe/Warsaw")).toLocalDateTime();
    }

    private InitiativeDto toView(pl.edu.pwr.io.community.InitiativeView i, Long viewerId) {
        boolean loggedIn = viewerId != null;
        // WNF-33: dokładne miejsce tylko dla zalogowanych; gość widzi przybliżenie
        String place = loggedIn ? i.meetingPlace() : "Miejsce zbiórki widoczne po zalogowaniu";
        Double lat = loggedIn ? i.lat() : null;
        Double lon = loggedIn ? i.lon() : null;
        String organizerName = users.findById(i.organizerId()).map(users::displayName)
                .orElse("Użytkownik usunięty");
        return new InitiativeDto(i.id(), i.complaintId(), organizerName, i.title(),
                i.description(), i.startsAt(), i.durationMinutes(), lat, lon, place,
                i.minParticipants(), i.maxParticipants(), i.state());
    }

    public record InitiativeDto(Long id, Long complaintId, String organizerName, String title,
                                String description, LocalDateTime startsAt, Integer durationMinutes,
                                Double lat, Double lon, String meetingPlace,
                                int minParticipants, Integer maxParticipants, String state) {}

    public record InitiativeDetailDto(InitiativeDto initiative,
                                      CommunityQueryService.ParticipationSummary participation) {}

    public record MyInitiativesDto(List<pl.edu.pwr.io.community.InitiativeBrief> organized,
                                   List<pl.edu.pwr.io.community.InitiativeBrief> participated) {}
}
