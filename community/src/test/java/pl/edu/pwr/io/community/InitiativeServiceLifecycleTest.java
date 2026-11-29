package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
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

import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.initiative.Pledge;
import pl.edu.pwr.io.community.initiative.PledgeRepository;
import pl.edu.pwr.io.community.initiative.Resource;
import pl.edu.pwr.io.community.initiative.ResourceRepository;
import pl.edu.pwr.io.community.initiative.Verification;
import pl.edu.pwr.io.community.initiative.VerificationRepository;

import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.support.SafetyAcceptance;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;
import pl.edu.pwr.io.events.InitiativeCancelledEvent;
import pl.edu.pwr.io.events.InitiativeCompletedEvent;
import pl.edu.pwr.io.events.InitiativeReportRejectedEvent;
import pl.edu.pwr.io.common.BusinessException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Cykl życia inicjatywy: tabela 4.2 pracy (WF-58…WF-69). */
class InitiativeServiceLifecycleTest {

    private InitiativeRepository initiatives;
    private ParticipationRepository participations;
    private CompletionReportRepository reports;
    private VerificationRepository verifications;
    private ConsultationRepository consultations;
    private SafetyAcceptanceRepository safetyAcceptances;
    private CommunityParamsService params;
    private ApplicationEventPublisher events;
    private ResourceRepository resources;
    private PledgeRepository pledges;
    private UserDirectory userDirectory;
    private InitiativeService service;

    @BeforeEach
    void setUp() {
        initiatives = mock(InitiativeRepository.class);
        participations = mock(ParticipationRepository.class);
        reports = mock(CompletionReportRepository.class);
        verifications = mock(VerificationRepository.class);
        consultations = mock(ConsultationRepository.class);
        safetyAcceptances = mock(SafetyAcceptanceRepository.class);
        params = mock(CommunityParamsService.class);
        events = mock(ApplicationEventPublisher.class);
        resources = mock(ResourceRepository.class);
        pledges = mock(PledgeRepository.class);
        userDirectory = mock(UserDirectory.class);
        service = new InitiativeService(initiatives, participations, reports, verifications,
                consultations, safetyAcceptances, resources, pledges, params, events, userDirectory);
        when(params.get()).thenReturn(CommunityParams.defaults());
    }

    private Initiative active(InitiativeState state) {
        Initiative initiative = new Initiative();
        initiative.setId(5L);
        initiative.setComplaintId(10L);
        initiative.setOrganizerId(1L);
        initiative.setMinParticipants(2);
        initiative.setMaxParticipants(3);
        initiative.setStartsAt(LocalDateTime.now().plusDays(2));
        initiative.setMeetingPlace("Rynek");
        initiative.setState(state);
        return initiative;
    }

    private Consultation approvedConsultation() {
        Consultation consultation = new Consultation();
        consultation.setComplaintId(10L);
        consultation.setResult(ConsultationResult.APPROVED);
        consultation.setComplaintAuthorId(7L);
        return consultation;
    }

    @Test
    @DisplayName("Decyzja moderatora: akceptacja PROPONOWANA → ZBIERANIE (tabela 4.2)")
    void moderatorAcceptsProposed() {
        Initiative initiative = active(InitiativeState.PROPONOWANA);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));

        service.moderatorDecision(5L, true, null);

        assertEquals(InitiativeState.ZBIERANIE_UCZESTNIKOW, initiative.getState());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Odmowa moderatora → ODRZUCONA + zdarzenie (tabela 4.2)")
    void moderatorRejectsProposed() {
        Initiative initiative = active(InitiativeState.PROPONOWANA);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));

        service.moderatorDecision(5L, false, "Nieodpowiednia kategoria");

        assertEquals(InitiativeState.ODRZUCONA, initiative.getState());
        verify(events).publishEvent(any(InitiativeCancelledEvent.class));
    }

    @Test
    @DisplayName("Zmiana terminu wymaga ponownych potwierdzeń (WF-60)")
    void rescheduleFlagsReconfirm() {
        Initiative initiative = active(InitiativeState.POTWIERDZONA);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));
        Participation going = new Participation(5L, 2L, ParticipationAnswer.YES);
        when(participations.findByInitiativeId(5L)).thenReturn(List.of(going));
        when(participations.findByInitiativeIdAndNeedsReconfirmTrue(5L)).thenReturn(List.of());
        when(participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(5L, ParticipationAnswer.YES))
                .thenReturn(0L);

        LocalDateTime newStart = LocalDateTime.now().plusDays(4);
        service.reschedule(5L, 1L, newStart, "Nowy Rynek", 51.1, 17.0, false);

        assertEquals(newStart, initiative.getStartsAt());
        assertTrue(going.isNeedsReconfirm());
        verify(events).publishEvent(any(pl.edu.pwr.io.events.InitiativeChangedEvent.class));
    }

    @Test
    @DisplayName("Zmiany terminu tylko organizator (WF-60, WNF-27)")
    void rescheduleOnlyOrganizer() {
        when(initiatives.findById(5L)).thenReturn(Optional.of(active(InitiativeState.POTWIERDZONA)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reschedule(5L, 99L, LocalDateTime.now().plusDays(4), null, null, null, false));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    @DisplayName("Anulowanie przez organizatora → ANULOWANA + zdarzenie (WF-61)")
    void organizerCancels() {
        Initiative initiative = active(InitiativeState.ZBIERANIE_UCZESTNIKOW);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));
        when(participations.findByInitiativeId(5L)).thenReturn(List.of());

        service.cancel(5L, 1L, "Rezygnacja", false);

        assertEquals(InitiativeState.ANULOWANA, initiative.getState());
        ArgumentCaptor<InitiativeCancelledEvent> captor = ArgumentCaptor.forClass(InitiativeCancelledEvent.class);
        verify(events).publishEvent(captor.capture());
        assertEquals("Rezygnacja", captor.getValue().reason());
    }

    @Test
    @DisplayName("Rozpoczęcie najwcześniej 1 h przed terminem (WF-65)")
    void startAllowedOnlyFromConfirmedAndWithin1h() {
        Initiative confirmed = active(InitiativeState.POTWIERDZONA);
        confirmed.setStartsAt(LocalDateTime.now().plusMinutes(30));
        when(initiatives.findById(5L)).thenReturn(Optional.of(confirmed));

        service.start(5L, 1L);
        assertEquals(InitiativeState.W_TRAKCIE, confirmed.getState());

        Initiative confirmedEarly = active(InitiativeState.POTWIERDZONA);
        confirmedEarly.setStartsAt(LocalDateTime.now().plusHours(5));
        when(initiatives.findById(6L)).thenReturn(Optional.of(confirmedEarly));
        assertThrows(BusinessException.class, () -> service.start(6L, 1L));

        Initiative collecting = active(InitiativeState.ZBIERANIE_UCZESTNIKOW);
        when(initiatives.findById(7L)).thenReturn(Optional.of(collecting));
        assertThrows(BusinessException.class, () -> service.start(7L, 1L));
    }

    @Test
    @DisplayName("Raport: 1–5 zdjęć, tylko W_TRAKCIE, tylko organizator (WF-66)")
    void submitReportValidations() {
        Initiative inProgress = active(InitiativeState.W_TRAKCIE);
        when(initiatives.findById(5L)).thenReturn(Optional.of(inProgress));

        assertThrows(BusinessException.class,
                () -> service.submitReport(5L, 1L, "opis", 5, List.of()));
        assertThrows(BusinessException.class,
                () -> service.submitReport(5L, 1L, "opis", 5,
                        List.of("a", "b", "c", "d", "e", "f")));
        assertThrows(BusinessException.class,
                () -> service.submitReport(5L, 99L, "opis", 5, List.of("a")));

        service.submitReport(5L, 1L, "Zebrane 8 worków", 5, List.of("photo-1"));
        assertEquals(InitiativeState.OCZEKUJE_NA_WERYFIKACJE, inProgress.getState());
        verify(reports).save(any(CompletionReport.class));
    }

    @Test
    @DisplayName("Potwierdzenie autora zgłoszenia kończy inicjatywę (WF-67)")
    void authorConfirmationCompletes() {
        Initiative awaiting = active(InitiativeState.OCZEKUJE_NA_WERYFIKACJE);
        when(initiatives.findById(5L)).thenReturn(Optional.of(awaiting));
        CompletionReport report = new CompletionReport();
        report.setId(9L);
        when(reports.findFirstByInitiativeIdOrderByCreatedAtDesc(5L)).thenReturn(Optional.of(report));
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(approvedConsultation()));

        service.verify(5L, 7L, true); // autor zgłoszenia

        assertEquals(InitiativeState.ZAKONCZONA, awaiting.getState());
        verify(events).publishEvent(any(InitiativeCompletedEvent.class));
    }

    @Test
    @DisplayName("Dwóch uczestników potwierdza wynik (WF-67)")
    void twoParticipantsConfirm() {
        Initiative awaiting = active(InitiativeState.OCZEKUJE_NA_WERYFIKACJE);
        when(initiatives.findById(5L)).thenReturn(Optional.of(awaiting));
        CompletionReport report = new CompletionReport();
        report.setId(9L);
        when(reports.findFirstByInitiativeIdOrderByCreatedAtDesc(5L)).thenReturn(Optional.of(report));
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(approvedConsultation()));
        Participation participant = new Participation(5L, 2L, ParticipationAnswer.YES);
        when(participations.findByInitiativeIdAndUserId(5L, 2L)).thenReturn(Optional.of(participant));
        when(verifications.findByReportIdAndUserId(9L, 2L)).thenReturn(Optional.empty());
        when(verifications.countByReportIdAndDecision(9L, Verification.VerificationDecision.CONFIRMS)).thenReturn(2L);

        service.verify(5L, 2L, true);

        assertEquals(InitiativeState.ZAKONCZONA, awaiting.getState());
    }

    @Test
    @DisplayName("Organizator nie potwierdza własnego raportu (WF-67)")
    void organizerCannotConfirm() {
        when(initiatives.findById(5L)).thenReturn(Optional.of(active(InitiativeState.OCZEKUJE_NA_WERYFIKACJE)));
        when(reports.findFirstByInitiativeIdOrderByCreatedAtDesc(5L))
                .thenReturn(Optional.of(new CompletionReport()));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.verify(5L, 1L, true));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    @DisplayName("Odrzucenie raportu przez moderatora → ANULOWANA + zdarzenie (WF-69)")
    void moderatorRejectsReport() {
        Initiative awaiting = active(InitiativeState.OCZEKUJE_NA_WERYFIKACJE);
        when(initiatives.findById(5L)).thenReturn(Optional.of(awaiting));

        service.moderatorResolveReport(5L, false, "Fałszywy raport", 9L);

        assertEquals(InitiativeState.ANULOWANA, awaiting.getState());
        verify(events).publishEvent(any(InitiativeReportRejectedEvent.class));
    }

    @Test
    @DisplayName("Automatyczne anulowanie przy braku minimum w dni akcji (WF-62, S6)")
    void autoCancelWithoutMinimum() {
        Initiative understaffed = active(InitiativeState.ZBIERANIE_UCZESTNIKOW);
        understaffed.setStartsAt(LocalDateTime.now().minusHours(1));
        when(initiatives.findByStateInAndStartsAtBefore(any(), any())).thenReturn(List.of(understaffed));
        when(participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(5L, ParticipationAnswer.YES))
                .thenReturn(1L); // mniej niż minParticipants=2

        service.autoCancelOverdue();

        assertEquals(InitiativeState.ANULOWANA, understaffed.getState());
        verify(events).publishEvent(any(InitiativeCancelledEvent.class));
    }

    @Test
    @DisplayName("Przypomnienie: tylko nie wysłane, przed terminem (WF-70, WNF-25)")
    void reminderMarking() {
        Initiative soon = active(InitiativeState.POTWIERDZONA);
        soon.setStartsAt(LocalDateTime.now().plusHours(20));
        Initiative reminded = active(InitiativeState.POTWIERDZONA);
        reminded.setStartsAt(LocalDateTime.now().plusHours(20));
        reminded.setReminderSentAt(LocalDateTime.now().minusHours(1));
        when(initiatives.findByStateInAndStartsAtBetween(any(), any(), any()))
                .thenReturn(List.of(soon, reminded));

        List<Initiative> due = service.findInitiativesForReminder();
        assertEquals(1, due.size());
        // markReminderSent doczytuje zarządzaną instancję (encje z read-only są odłączone)
        when(initiatives.findById(soon.getId())).thenReturn(Optional.of(soon));
        service.markReminderSent(soon);
        assertTrue(soon.getReminderSentAt() != null);
    }

    @Test
    @DisplayName("Zasoby: dodaje organizator, deklaracja idempotentna (WF-63, WNF-21)")
    void resourcesAndPledges() {
        when(initiatives.findById(5L)).thenReturn(Optional.of(active(InitiativeState.ZBIERANIE_UCZESTNIKOW)));
        Resource resource = new Resource(5L, "Worki", 10);
        when(resources.save(any())).thenReturn(resource);

        Resource saved = service.addResource(5L, 1L, "Worki", 10);
        assertEquals("Worki", saved.getName());

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.addResource(5L, 2L, "Rękawice", 5));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatus());

        Pledge existing = new Pledge(1L, 2L, 2);
        when(pledges.findByResourceIdAndUserId(1L, 2L)).thenReturn(Optional.of(existing));
        service.pledge(1L, 2L, 4);
        assertEquals(4, existing.getQuantity());
        verify(pledges).save(existing);
    }

    @Test
    @DisplayName("Akceptacja zasad bezpieczeństwa zapisuje wersję (WF-55)")
    void safetyAcceptanceStoredOnce() {
        // pierwsza akceptacja zapisuje, ponowna – już nie (idempotencja, WNF-21)
        when(safetyAcceptances.existsByUserIdAndRulesVersion(2L, "1.0")).thenReturn(false, true);

        service.acceptSafetyRules(2L);
        verify(safetyAcceptances).save(any(SafetyAcceptance.class));

        service.acceptSafetyRules(2L);
        verify(safetyAcceptances).save(any(SafetyAcceptance.class)); // wciąż jedno zapisanie
        assertTrue(service.hasAcceptedSafetyRules(2L));
    }
}
