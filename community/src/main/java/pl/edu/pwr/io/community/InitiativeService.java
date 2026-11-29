package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.initiative.CompletionReport;
import pl.edu.pwr.io.community.initiative.CompletionReportRepository;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;
import pl.edu.pwr.io.community.ParticipationAnswer;
import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.initiative.Pledge;
import pl.edu.pwr.io.community.initiative.ICalendarExporter;
import pl.edu.pwr.io.community.initiative.PledgeRepository;
import pl.edu.pwr.io.community.initiative.Resource;
import pl.edu.pwr.io.community.initiative.ResourceRepository;
import pl.edu.pwr.io.community.initiative.Verification;
import pl.edu.pwr.io.community.initiative.VerificationRepository;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;
import pl.edu.pwr.io.events.InitiativeCancelledEvent;
import pl.edu.pwr.io.events.InitiativeChangedEvent;
import pl.edu.pwr.io.events.InitiativeCompletedEvent;
import pl.edu.pwr.io.events.InitiativeConfirmedEvent;
import pl.edu.pwr.io.events.InitiativeCreatedEvent;
import pl.edu.pwr.io.events.InitiativeReportRejectedEvent;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inicjatywy mieszkańców i ankieta udziału (WF-52…WF-69, tabela 4.2 pracy).
 * Maszyna stanów z blokowaniem optymistycznym (WNF-22); idempotentne deklaracje
 * dzięki unikalności (initiative_id, user_id) (WNF-21).
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class InitiativeService {

    private final InitiativeRepository initiatives;
    private final ParticipationRepository participations;
    private final CompletionReportRepository reports;
    private final VerificationRepository verifications;
    private final ConsultationRepository consultations;
    private final SafetyAcceptanceRepository safetyAcceptances;
    private final pl.edu.pwr.io.community.initiative.ResourceRepository resources;
    private final pl.edu.pwr.io.community.initiative.PledgeRepository pledges;
    private final CommunityParamsService params;
    private final ApplicationEventPublisher events;
    private final UserDirectory userDirectory;

    private static final Set<InitiativeState> ACTIVE = Set.of(
            InitiativeState.PROPONOWANA, InitiativeState.ZBIERANIE_UCZESTNIKOW,
            InitiativeState.POTWIERDZONA, InitiativeState.W_TRAKCIE,
            InitiativeState.OCZEKUJE_NA_WERYFIKACJE);

    /** Utworzenie inicjatywy dla zakwalifikowanego zgłoszenia (WF-52…WF-54, WNF-29). */
    public InitiativeView create(Long complaintId, Long organizerId, String title, String description,
                             LocalDateTime startsAt, Integer durationMinutes,
                             Double lat, Double lon, String meetingPlace,
                             Integer minParticipants, Integer maxParticipants) {

        Consultation consultation = consultations.findByComplaintId(complaintId)
                .orElseThrow(() -> new BusinessException(
                        "To zgłoszenie nie zostało zakwalifikowane do samoorganizacji", HttpStatus.CONFLICT));
        if (consultation.isBlockedByObjection()) {
            throw new BusinessException("Instytucja zgłosiła sprzeciw wobec samoorganizacji tego problemu",
                    HttpStatus.CONFLICT);
        }
        if (consultation.getResult() != ConsultationResult.APPROVED) {
            throw new BusinessException("Problem nie został jeszcze zakwalifikowany do rozwiązania przez mieszkańców",
                    HttpStatus.CONFLICT);
        }
        if (initiatives.findFirstByComplaintIdAndStateIn(complaintId, List.copyOf(ACTIVE)).isPresent()) {
            throw new BusinessException("Dla tego zgłoszenia istnieje już aktywna inicjatywa", HttpStatus.CONFLICT);
        }
        // Faza 2: polityka wymagania potwierdzonej tożsamości organizatora (community_config)
        if (params.get().requireIdentityVerifiedInitiatives() && !userDirectory.isIdentityVerified(organizerId)) {
            throw new BusinessException(
                    "Utworzenie inicjatywy wymaga potwierdzonej tożsamości (IDENTITY_VERIFIED)",
                    HttpStatus.FORBIDDEN);
        }
        long createdLastWeek = initiatives.countByOrganizerIdAndCreatedAtAfter(
                organizerId, LocalDateTime.now().minusDays(7));
        if (createdLastWeek >= params.get().limitInitiativesPerWeek()) {
            throw new BusinessException("Osiągnięto limit inicjatyw (3 na tydzień) – spróbuj później",
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        CommunityParamsServiceHolder p = new CommunityParamsServiceHolder(params.get());
        validateSchedule(startsAt, p.minLeadHours(), p.maxLeadDays());
        int min = minParticipants == null ? (int) p.defaultMinParticipants() : minParticipants;
        if (min < 1 || min > 200) {
            throw new BusinessException("Minimalna liczba uczestników jest nieprawidłowa", HttpStatus.BAD_REQUEST);
        }
        if (maxParticipants != null && maxParticipants < min) {
            throw new BusinessException("Limit uczestników nie może być mniejszy od minimum", HttpStatus.BAD_REQUEST);
        }
        if (durationMinutes != null && (durationMinutes < 15 || durationMinutes > 24 * 60)) {
            throw new BusinessException("Przewidywany czas trwania musi mieścić się w zakresie 15 min – 24 h",
                    HttpStatus.BAD_REQUEST);
        }

        boolean needsModerator = consultation.getPolicyLevel()
                == pl.edu.pwr.io.community.SelfOrganizationLevel.CONDITIONAL;

        Initiative initiative = new Initiative();
        initiative.setComplaintId(complaintId);
        initiative.setOrganizerId(organizerId);
        initiative.setTitle(title);
        initiative.setDescription(description);
        initiative.setStartsAt(startsAt);
        initiative.setDurationMinutes(durationMinutes);
        initiative.setLat(lat);
        initiative.setLon(lon);
        initiative.setMeetingPlace(meetingPlace);
        initiative.setMinParticipants(min);
        initiative.setMaxParticipants(maxParticipants);
        initiative.setState(needsModerator ? InitiativeState.PROPONOWANA : InitiativeState.ZBIERANIE_UCZESTNIKOW);
        Initiative saved = initiatives.save(initiative);

        events.publishEvent(new InitiativeCreatedEvent(complaintId, consultation.getComplaintAuthorId(),
                saved.getId(), title, startsAt, java.util.List.of()));
        return view(saved);
    }

    /** Akceptacja lub odmowa moderatora dla inicjatywy w stanie PROPONOWANA (tabela 4.2). */
    public void moderatorDecision(Long initiativeId, boolean accept, String reason) {
        Initiative initiative = get(initiativeId);
        if (initiative.getState() != InitiativeState.PROPONOWANA) {
            throw new BusinessException("Inicjatywa nie oczekuje na decyzję moderatora", HttpStatus.CONFLICT);
        }
        if (accept) {
            initiative.setState(InitiativeState.ZBIERANIE_UCZESTNIKOW);
            initiatives.save(initiative);
        } else {
            initiative.setState(InitiativeState.ODRZUCONA);
            initiatives.save(initiative);
            events.publishEvent(new InitiativeCancelledEvent(
                    initiative.getComplaintId(), initiativeId, "Inicjatywę odrzucił moderator" +
                    (reason == null ? "" : ": " + reason), java.util.List.of()));
        }
    }

    /**
     * Deklaracja udziału (WF-55, WF-56, WF-59): wymaga akceptacji zasad bezpieczeństwa,
     * idempotentna, z listą rezerwową po osiągnięciu limitu.
     */
    public void declare(Long initiativeId, Long userId, ParticipationAnswer answer) {
        Initiative initiative = get(initiativeId);
        if (initiative.getState() != InitiativeState.ZBIERANIE_UCZESTNIKOW
                && initiative.getState() != InitiativeState.POTWIERDZONA) {
            throw new BusinessException("Inicjatywa nie przyjmuje już deklaracji", HttpStatus.CONFLICT);
        }
        if (initiative.getStartsAt().isBefore(LocalDateTime.now())) {
            throw new BusinessException("Inicjatywa już się rozpoczęła", HttpStatus.CONFLICT);
        }
        if (answer == ParticipationAnswer.YES
                && !safetyAcceptances.existsByUserIdAndRulesVersion(userId, params.get().safetyRulesVersion())) {
            throw new BusinessException("Przed pierwszą deklaracją udziału zaakceptuj zasady bezpieczeństwa",
                    HttpStatus.PRECONDITION_REQUIRED);
        }

        Participation participation = participations.findByInitiativeIdAndUserId(initiativeId, userId).orElse(null);
        boolean previouslyGoing = participation != null
                && participation.getAnswer() == ParticipationAnswer.YES
                && !participation.isWaitlisted();

        if (participation == null) {
            participation = new Participation(initiativeId, userId, answer);
        }
        participation.setAnswer(answer);
        participation.setNeedsReconfirm(false);

        long confirmedCount = participations
                .countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(initiativeId, ParticipationAnswer.YES);
        Integer max = initiative.getMaxParticipants();
        boolean waitlisted = answer == ParticipationAnswer.YES && max != null && confirmedCount >= max;
        participation.setWaitlisted(waitlisted);
        participations.save(participation);

        if (previouslyGoing && answer != ParticipationAnswer.YES) {
            promoteFromWaitlist(initiative); // zwolniło się miejsce (WF-59)
        }
        recomputeConfirmedState(initiative);
    }

    /** Akceptacja zasad bezpieczeństwa i dobrowolności udziału (WF-55). */
    public void acceptSafetyRules(Long userId) {
        String version = params.get().safetyRulesVersion();
        if (!safetyAcceptances.existsByUserIdAndRulesVersion(userId, version)) {
            safetyAcceptances.save(new pl.edu.pwr.io.community.support.SafetyAcceptance(userId, version));
        }
    }

    /** Czy mieszkaniec zaakceptował aktualną wersję zasad (WF-55). */
    @Transactional(readOnly = true)
    public boolean hasAcceptedSafetyRules(Long userId) {
        return safetyAcceptances.existsByUserIdAndRulesVersion(userId, params.get().safetyRulesVersion());
    }

    /** Zmiana stanu POTWIERDZONA ↔ ZBIERANIE_UCZESTNIKOW po każdej deklaracji (tabela 4.2). */
    private void recomputeConfirmedState(Initiative initiative) {
        long yesCount = participations
                .countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(
                        initiative.getId(), ParticipationAnswer.YES);
        if (yesCount >= initiative.getMinParticipants()
                && initiative.getState() == InitiativeState.ZBIERANIE_UCZESTNIKOW) {
            initiative.setState(InitiativeState.POTWIERDZONA);
            initiatives.save(initiative);
            events.publishEvent(new InitiativeConfirmedEvent(
                    initiative.getComplaintId(), initiative.getId(), (int) yesCount,
                    goingUserIds(initiative.getId())));
        } else if (yesCount < initiative.getMinParticipants()
                && initiative.getState() == InitiativeState.POTWIERDZONA) {
            initiative.setState(InitiativeState.ZBIERANIE_UCZESTNIKOW);
            initiatives.save(initiative);
        }
    }

    /** Awans pierwszej osoby z listy rezerwowej po zwolnieniu miejsca (WF-59). */
    private void promoteFromWaitlist(Initiative initiative) {
        Integer max = initiative.getMaxParticipants();
        if (max == null) {
            return;
        }
        while (participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(
                initiative.getId(), ParticipationAnswer.YES) < max) {
            List<Participation> waiting = participations
                    .findByInitiativeIdAndAnswerOrderByDeclaredAtAsc(initiative.getId(), ParticipationAnswer.YES)
                    .stream().filter(Participation::isWaitlisted).toList();
            if (waiting.isEmpty()) {
                return;
            }
            Participation next = waiting.get(0);
            next.setWaitlisted(false);
            participations.save(next);
        }
    }

    /** Zmiana terminu lub miejsca przez organizatora (WF-60): wymaga ponownych potwierdzeń. */
    public void reschedule(Long initiativeId, Long userId, LocalDateTime newStartsAt,
                           String newMeetingPlace, Double lat, Double lon, boolean isModerator) {
        Initiative initiative = get(initiativeId);
        assertOrganizerOrModerator(initiative, userId, isModerator);
        if (initiative.getState() != InitiativeState.ZBIERANIE_UCZESTNIKOW
                && initiative.getState() != InitiativeState.POTWIERDZONA) {
            throw new BusinessException("Termin można zmieniać tylko przed rozpoczęciem akcji", HttpStatus.CONFLICT);
        }
        CommunityParamsServiceHolder p = new CommunityParamsServiceHolder(params.get());
        validateSchedule(newStartsAt, p.minLeadHours(), p.maxLeadDays());

        initiative.setStartsAt(newStartsAt);
        if (newMeetingPlace != null) {
            initiative.setMeetingPlace(newMeetingPlace);
        }
        if (lat != null) {
            initiative.setLat(lat);
        }
        if (lon != null) {
            initiative.setLon(lon);
        }
        initiatives.save(initiative);

        List<Participation> toReconfirm = participations.findByInitiativeIdAndNeedsReconfirmTrue(initiativeId);
        participations.findByInitiativeId(initiativeId).stream()
                .filter(participation -> participation.getAnswer() == ParticipationAnswer.YES && !participation.isWaitlisted())
                .forEach(participation -> {
                    participation.setNeedsReconfirm(true);
                    participations.save(participation);
                });

        events.publishEvent(new InitiativeChangedEvent(
                initiative.getComplaintId(), initiativeId, newStartsAt, initiative.getMeetingPlace(),
                goingUserIds(initiativeId)));
    }

    /** Anulowanie przez organizatora lub moderatora z podaniem przyczyny (WF-61). */
    public void cancel(Long initiativeId, Long userId, String reason, boolean isModerator) {
        Initiative initiative = get(initiativeId);
        assertOrganizerOrModerator(initiative, userId, isModerator);
        if (initiative.getState().isTerminal()) {
            throw new BusinessException("Inicjatywa jest już zakończona", HttpStatus.CONFLICT);
        }
        initiative.setState(InitiativeState.ANULOWANA);
        initiatives.save(initiative);
        events.publishEvent(new InitiativeCancelledEvent(
                initiative.getComplaintId(), initiativeId,
                reason == null ? "Inicjatywa została anulowana" : reason,
                goingUserIds(initiativeId)));
    }

    /** Rozpoczęcie akcji najwcześniej 1 h przed terminem (WF-65). */
    public void start(Long initiativeId, Long userId) {
        Initiative initiative = get(initiativeId);
        if (!initiative.organizerIs(userId)) {
            throw new BusinessException("Tylko organizator może rozpocząć inicjatywę", HttpStatus.FORBIDDEN);
        }
        if (initiative.getState() != InitiativeState.POTWIERDZONA) {
            throw new BusinessException("Rozpocząć można tylko inicjatywę POTWIERDZONĄ", HttpStatus.CONFLICT);
        }
        if (initiative.getStartsAt().isAfter(LocalDateTime.now().plusHours(1))) {
            throw new BusinessException("Rozpoczęcie jest możliwe najwcześniej 1 godzinę przed terminem",
                    HttpStatus.CONFLICT);
        }
        initiative.setState(InitiativeState.W_TRAKCIE);
        initiatives.save(initiative);
    }

    /** Raport końcowy organizatora (WF-66): 1–5 zdjęć, opis, liczba uczestników. */
    public void submitReport(Long initiativeId, Long organizerId, String description,
                             int actualParticipants, List<String> photoKeys) {
        Initiative initiative = get(initiativeId);
        if (!initiative.organizerIs(organizerId)) {
            throw new BusinessException("Tylko organizator może dodać raport", HttpStatus.FORBIDDEN);
        }
        if (initiative.getState() != InitiativeState.W_TRAKCIE) {
            throw new BusinessException("Raport można dodać tylko dla inicjatywy W_TRAKCIE", HttpStatus.CONFLICT);
        }
        if (photoKeys == null || photoKeys.isEmpty() || photoKeys.size() > 5) {
            throw new BusinessException("Raport wymaga od 1 do 5 zdjęć", HttpStatus.BAD_REQUEST);
        }
        CompletionReport report = new CompletionReport();
        report.setInitiativeId(initiativeId);
        report.setOrganizerId(organizerId);
        report.setDescription(description);
        report.setActualParticipants(actualParticipants);
        report.setPhotoKeys(List.copyOf(photoKeys));
        reports.save(report);

        initiative.setState(InitiativeState.OCZEKUJE_NA_WERYFIKACJE);
        initiatives.save(initiative);
    }

    /**
     * Potwierdzenie lub zakwestionowanie wyniku (WF-67, WF-69): potwierdza autor zgłoszenia
     * albo co najmniej dwóch uczestników innych niż organizator.
     */
    public void verify(Long initiativeId, Long userId, boolean confirms) {
        Initiative initiative = get(initiativeId);
        if (initiative.getState() != InitiativeState.OCZEKUJE_NA_WERYFIKACJE) {
            throw new BusinessException("Inicjatywa nie oczekuje na weryfikację", HttpStatus.CONFLICT);
        }
        CompletionReport report = reports.findFirstByInitiativeIdOrderByCreatedAtDesc(initiativeId)
                .orElseThrow(() -> BusinessException.notFound("Brak raportu dla inicjatywy"));
        if (initiative.organizerIs(userId)) {
            throw new BusinessException("Organizator nie potwierdza własnego raportu", HttpStatus.FORBIDDEN);
        }
        Consultation consultation = consultations.findByComplaintId(initiative.getComplaintId()).orElse(null);
        boolean isComplaintAuthor = consultation != null
                && userId.equals(consultation.getComplaintAuthorId());
        boolean isParticipant = participations.findByInitiativeIdAndUserId(initiativeId, userId)
                .map(p -> p.getAnswer() == ParticipationAnswer.YES && !p.isWaitlisted())
                .orElse(false);
        if (!isComplaintAuthor && !isParticipant) {
            throw new BusinessException("Potwierdzić mogą autor zgłoszenia lub uczestnicy akcji", HttpStatus.FORBIDDEN);
        }

        Verification existing = verifications.findByReportIdAndUserId(report.getId(), userId).orElse(null);
        Verification.VerificationDecision decision = confirms
                ? Verification.VerificationDecision.CONFIRMS
                : Verification.VerificationDecision.DISPUTES;
        if (existing != null) {
            existing.setDecision(decision);
            verifications.save(existing);
        } else {
            verifications.save(new Verification(report.getId(), userId, decision));
        }

        if (confirms) {
            long confirming = verifications.countByReportIdAndDecision(
                    report.getId(), Verification.VerificationDecision.CONFIRMS);
            if (isComplaintAuthor || confirming >= 2) {
                complete(initiative);
            }
        }
    }

    /** Decyzja moderatora o raporcie (WF-67 brak potwierdzeń w 7 dni, WF-69 odrzucenie). */
    public void moderatorResolveReport(Long initiativeId, boolean accept, String reason, Long moderatorId) {
        Initiative initiative = get(initiativeId);
        if (initiative.getState() != InitiativeState.OCZEKUJE_NA_WERYFIKACJE) {
            throw new BusinessException("Inicjatywa nie oczekuje na decyzję moderatora", HttpStatus.CONFLICT);
        }
        if (accept) {
            complete(initiative);
        } else {
            initiative.setState(InitiativeState.ANULOWANA);
            initiatives.save(initiative);
            events.publishEvent(new InitiativeReportRejectedEvent(
                    initiative.getComplaintId(), initiativeId,
                    reason == null ? "Raport odrzucony przez moderatora" : reason));
        }
    }

    private void complete(Initiative initiative) {
        initiative.setState(InitiativeState.ZAKONCZONA);
        initiatives.save(initiative);
        events.publishEvent(new InitiativeCompletedEvent(
                initiative.getComplaintId(), initiative.getId(),
                goingUserIds(initiative.getId())));
    }

    /** Anulowanie, gdy w chwili rozpoczęcia nie osiągnięto minimum (WF-62, S6) – zadanie okresowe. */
    public void autoCancelOverdue() {
        List<InitiativeState> collecting = List.of(InitiativeState.ZBIERANIE_UCZESTNIKOW, InitiativeState.POTWIERDZONA);
        for (Initiative initiative : initiatives.findByStateInAndStartsAtBefore(collecting, LocalDateTime.now())) {
            long yes = participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(
                    initiative.getId(), ParticipationAnswer.YES);
            if (yes < initiative.getMinParticipants()) {
                initiative.setState(InitiativeState.ANULOWANA);
                initiatives.save(initiative);
                events.publishEvent(new InitiativeCancelledEvent(
                        initiative.getComplaintId(), initiative.getId(),
                        "Za mało uczestników – inicjatywa anulowana automatycznie",
                        goingUserIds(initiative.getId())));
            }
        }
    }

    /** Przypomnienie ok. 24 h przed terminem (WF-70) – znacznik zapobiega duplikatom (WNF-25). */
    public List<Initiative> findInitiativesForReminder() {
        LocalDateTime now = LocalDateTime.now();
        long lead = params.get().reminderLeadHours();
        return initiatives
                .findByStateInAndStartsAtBetween(
                        List.of(InitiativeState.ZBIERANIE_UCZESTNIKOW, InitiativeState.POTWIERDZONA),
                        now, now.plusHours(lead))
                .stream()
                .filter(i -> i.getReminderSentAt() == null)
                .toList();
    }

    /**
     * Oznacza przypomnienie jako wysłane. Encja przychodzi z zapytania read-only
     * (odłączona, niezainicjalizowana wersja) — ponownie doczytujemy zarządzaną
     * instancję, bo save() odłączonej encji kończy się PropertyValueException.
     */
    public void markReminderSent(Initiative initiative) {
        initiatives.findById(initiative.getId()).ifPresent(managed -> {
            managed.setReminderSentAt(LocalDateTime.now());
            initiatives.save(managed);
        });
    }

    /** Inicjatywa raportu bez weryfikacji dłużej niż 7 dni – do decyzji moderatora (WF-67). */
    @Transactional(readOnly = true)
    public List<Initiative> findAwaitingVerificationOver7Days() {
        return initiatives.findByStateInAndStartsAtBefore(
                List.of(InitiativeState.OCZEKUJE_NA_WERYFIKACJE), LocalDateTime.now().minusDays(7));
    }

    /** Czy użytkownik organizuje aktywną inicjatywę tego zgłoszenia (WF-49). */
    @Transactional(readOnly = true)
    public boolean organizesActive(Long complaintId, Long userId) {
        return initiatives.findFirstByComplaintIdAndStateIn(complaintId,
                        List.of(InitiativeState.PROPONOWANA, InitiativeState.ZBIERANIE_UCZESTNIKOW,
                                InitiativeState.POTWIERDZONA, InitiativeState.W_TRAKCIE,
                                InitiativeState.OCZEKUJE_NA_WERYFIKACJE))
                .map(i -> i.organizerIs(userId))
                .orElse(false);
    }

    /** Lista deklarujących udział – odbiorcy powiadomień (WF-70); używa też harmonogram. */
    public List<Long> goingParticipants(Long initiativeId) {
        return goingUserIds(initiativeId);
    }

    /** Lista deklarujących udział – odbiorcy powiadomień (WF-70). */
    private List<Long> goingUserIds(Long initiativeId) {
        return participations.findByInitiativeId(initiativeId).stream()
                .filter(p -> p.getAnswer() == ParticipationAnswer.YES)
                .map(Participation::getUserId)
                .toList();
    }

    private void assertOrganizerOrModerator(Initiative initiative, Long userId, boolean isModerator) {
        if (isModerator) {
            return;
        }
        if (!initiative.organizerIs(userId)) {
            throw new BusinessException("Tylko organizator może wykonać tę operację", HttpStatus.FORBIDDEN);
        }
    }

    private Initiative get(Long id) {
        return initiatives.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Inicjatywa nie istnieje"));
    }

    /** Wszystkie inicjatywy zgłoszenia (historia + aktywna). */
    @Transactional(readOnly = true)
    public List<InitiativeView> forComplaint(Long complaintId) {
        return initiatives.findByComplaintIdOrderByCreatedAtDesc(complaintId).stream()
                .map(InitiativeService::view)
                .toList();
    }

    /** Pełne dane inicjatywy dla warstwy web (szczegóły, WNF-33). */
    @Transactional(readOnly = true)
    public InitiativeView getPublic(Long id) {
        return view(get(id));
    }

    /** Eksport terminu do iCalendar (WF-64). */
    @Transactional(readOnly = true)
    public String calendarFor(Long id) {
        return ICalendarExporter.export(get(id));
    }

    private static InitiativeView view(Initiative i) {
        return new InitiativeView(i.getId(), i.getComplaintId(), i.getOrganizerId(), i.getTitle(),
                i.getDescription(), i.getStartsAt(), i.getDurationMinutes(), i.getLat(), i.getLon(),
                i.getMeetingPlace(), i.getMinParticipants(), i.getMaxParticipants(),
                i.getState() == null ? null : i.getState().name(), i.getCreatedAt());
    }

    /** Dodanie potrzebnego zasobu przez organizatora (WF-63). */
    public Resource addResource(Long initiativeId, Long userId, String name, int quantity) {
        Initiative initiative = get(initiativeId);
        if (!initiative.organizerIs(userId)) {
            throw new BusinessException("Tylko organizator definiuje zasoby", HttpStatus.FORBIDDEN);
        }
        if (quantity < 1 || quantity > 10_000) {
            throw new BusinessException("Liczba sztuk zasobu jest nieprawidłowa", HttpStatus.BAD_REQUEST);
        }
        return resources.save(new Resource(initiativeId, name, quantity));
    }

    /** Deklaracja uczestnika: co i ile przyniesie (WF-63); idempotentna (WNF-21). */
    public void pledge(Long resourceId, Long userId, int quantity) {
        if (quantity < 1 || quantity > 10_000) {
            throw new BusinessException("Liczba sztuk jest nieprawidłowa", HttpStatus.BAD_REQUEST);
        }
        Pledge existing = pledges.findByResourceIdAndUserId(resourceId, userId).orElse(null);
        if (existing != null) {
            existing.setQuantity(quantity);
            pledges.save(existing);
        } else {
            pledges.save(new Pledge(resourceId, userId, quantity));
        }
    }

    /** Lista zasobów wraz z deklaracjami (WF-63). */
    @Transactional(readOnly = true)
    public List<ResourceWithPledges> resourcesWithPledges(Long initiativeId) {
        List<Resource> all = resources.findByInitiativeId(initiativeId);
        if (all.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Pledge>> byResource = pledges
                .findByResourceIdIn(all.stream().map(Resource::getId).toList())
                .stream()
                .collect(java.util.stream.Collectors.groupingBy(Pledge::getResourceId));
        return all.stream()
                .map(r -> new ResourceWithPledges(r.getId(), r.getName(), r.getQuantity(),
                        byResource.getOrDefault(r.getId(), List.of()).stream()
                                .map(p -> new PledgeEntry(p.getUserId(), p.getQuantity()))
                                .toList()))
                .toList();
    }

    public record PledgeEntry(Long userId, int quantity) {}

    public record ResourceWithPledges(Long id, String name, int quantity, List<PledgeEntry> pledges) {}

    /**
     * RODO (Faza 4): wycofanie deklaracji udziału użytkownika we WSZYSTKICH
     * nadchodzących inicjatywach przy usuwaniu konta. Deklaracje na inicjatywy
     * już zakończone pozostają (dane historyczne, pseudonimizowane identyfikatorem).
     * Zwraca liczbę usuniętych deklaracji; miejsce na liście przejmuje kolejna
     * osoba z listy rezerwowej (ten sam mechanizm co przy anulowaniu udziału).
     */
    public int withdrawFutureParticipations(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        List<Participation> mine = participations.findByUserId(userId);
        int removed = 0;
        for (Participation participation : mine) {
            var initiative = initiatives.findById(participation.getInitiativeId()).orElse(null);
            boolean future = initiative != null && initiative.getStartsAt() != null
                    && initiative.getStartsAt().isAfter(now);
            if (future) {
                boolean wasConfirmedGoing = !participation.isWaitlisted() && !participation.isNeedsReconfirm()
                        && participation.getAnswer() == ParticipationAnswer.YES;
                participations.delete(participation);
                removed++;
                if (wasConfirmedGoing) {
                    promoteFromWaitlist(initiative);
                }
            }
        }
        if (removed > 0) {
            log.info("RODO: usunięto {} deklaracji udziału w nadchodzących inicjatywach (user {})",
                    removed, userId);
        }
        return removed;
    }

    private void validateSchedule(LocalDateTime startsAt, long minLeadHours, long maxLeadDays) {
        LocalDateTime now = LocalDateTime.now();
        if (startsAt.isBefore(now.plusHours(minLeadHours))) {
            throw new BusinessException("Termin inicjatywy musi przypadać co najmniej 24 h od teraz",
                    HttpStatus.BAD_REQUEST);
        }
        if (startsAt.isAfter(now.plusDays(maxLeadDays))) {
            throw new BusinessException("Termin inicjatywy nie może być późniejszy niż 60 dni od teraz",
                    HttpStatus.BAD_REQUEST);
        }
    }

    /** Prosty nośnik parametrów walidacji (unika wielokrotnego odczytu konfiguracji). */
    private record CommunityParamsServiceHolder(pl.edu.pwr.io.community.CommunityParams params) {
        long minLeadHours() { return params.initiativeMinLeadHours(); }
        long maxLeadDays() { return params.initiativeMaxLeadDays(); }
        long defaultMinParticipants() { return params.initiativeDefaultMinParticipants(); }
    }
}
