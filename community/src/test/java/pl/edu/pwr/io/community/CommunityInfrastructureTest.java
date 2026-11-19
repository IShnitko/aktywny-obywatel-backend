package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.support.ConfigEntry;
import pl.edu.pwr.io.community.support.ConfigEntryRepository;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.events.InitiativeReminderEvent;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintStatusChangedEvent;
import pl.edu.pwr.io.events.InitiativeObjectionReceivedEvent;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Koordynator zdarzeń, zadania okresowe, parametry, iCalendar (WF-40, WF-62, WF-70, WNF-25, WF-64). */
class CommunityInfrastructureTest {

    // ---------- CommunityEventCoordinator ----------

    @Test
    @DisplayName("Utworzenie zgłoszenia uruchamia konsultację (WF-35)")
    void coordinatorStartsConsultation() {
        ConsultationService consultationService = mock(ConsultationService.class);
        InitiativeService initiativeService = mock(InitiativeService.class);
        InitiativeRepository initiatives = mock(InitiativeRepository.class);
        DiscussionService discussionService = mock(DiscussionService.class);
        CommunityEventCoordinator coordinator = new CommunityEventCoordinator(
                consultationService, initiativeService, initiatives, discussionService);

        ComplaintCreatedEvent event = new ComplaintCreatedEvent(10L, 7L, "cleaning", "ul. A 1", false);
        coordinator.onComplaintCreated(event);
        verify(consultationService).startForComplaint(event);
    }

    @Test
    @DisplayName("RESOLVED → anulowanie konsultacji i aktywnej inicjatywy (WF-62)")
    void coordinatorCancelsOnResolved() {
        ConsultationService consultationService = mock(ConsultationService.class);
        InitiativeService initiativeService = mock(InitiativeService.class);
        InitiativeRepository initiatives = mock(InitiativeRepository.class);
        DiscussionService discussionService = mock(DiscussionService.class);
        CommunityEventCoordinator coordinator = new CommunityEventCoordinator(
                consultationService, initiativeService, initiatives, discussionService);

        Initiative activeInitiative = new Initiative();
        activeInitiative.setId(5L);
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any()))
                .thenReturn(Optional.of(activeInitiative));

        coordinator.onComplaintStatusChanged(new ComplaintStatusChangedEvent(10L, "RESOLVED", null, null, null));

        verify(consultationService).cancelForComplaint(10L);
        verify(initiativeService).cancel(eq(5L), any(), any(), eq(true));

        coordinator.onComplaintStatusChanged(new ComplaintStatusChangedEvent(10L, "IN_PROGRESS", null, null, null));
        verify(discussionService).postSystemMessage(eq(10L), any());
    }

    @Test
    @DisplayName("Sprzeciw instytucji blokuje samoorganizację i anuluje (WF-40)")
    void coordinatorHandlesObjection() {
        ConsultationService consultationService = mock(ConsultationService.class);
        InitiativeService initiativeService = mock(InitiativeService.class);
        InitiativeRepository initiatives = mock(InitiativeRepository.class);
        DiscussionService discussionService = mock(DiscussionService.class);
        CommunityEventCoordinator coordinator = new CommunityEventCoordinator(
                consultationService, initiativeService, initiatives, discussionService);
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.empty());

        coordinator.onObjection(new InitiativeObjectionReceivedEvent(10L, "Zarząd Zieleni", "Planowana rewitalizacja"));

        verify(consultationService).blockByObjection(10L, "Planowana rewitalizacja");
        verify(initiativeService, never()).cancel(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("Błąd listenera nie przerywa przetwarzania (odporność)")
    void coordinatorSwallowsErrors() {
        ConsultationService consultationService = mock(ConsultationService.class);
        doThrow(new RuntimeException("boom")).when(consultationService).startForComplaint(any());
        CommunityEventCoordinator coordinator = new CommunityEventCoordinator(
                consultationService, mock(InitiativeService.class), mock(InitiativeRepository.class),
                mock(DiscussionService.class));

        coordinator.onComplaintCreated(new ComplaintCreatedEvent(10L, 7L, "cleaning", "ul. A 1", false));
        // brak wyjątku = test zaliczony
    }

    // ---------- CommunityScheduler ----------

    @Test
    @DisplayName("Przypomnienia: zdarzenie + znacznik wysyłki (WF-70, WNF-25)")
    void schedulerSendsRemindersOnce() {
        InitiativeService initiativeService = mock(InitiativeService.class);
        ConsultationService consultationService = mock(ConsultationService.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        CommunityScheduler scheduler = new CommunityScheduler(consultationService, initiativeService, events);

        Initiative due = new Initiative();
        due.setId(5L);
        due.setComplaintId(10L);
        when(initiativeService.findInitiativesForReminder()).thenReturn(List.of(due));

        scheduler.sendReminders();

        ArgumentCaptor<InitiativeReminderEvent> captor = ArgumentCaptor.forClass(InitiativeReminderEvent.class);
        verify(events).publishEvent(captor.capture());
        assertEquals(5L, captor.getValue().initiativeId());
        verify(initiativeService).markReminderSent(due);
    }

    @Test
    @DisplayName("Awaria zadania okresowego nie zabija harmonogramu (WNF-25)")
    void schedulerSurvivesFailures() {
        InitiativeService initiativeService = mock(InitiativeService.class);
        when(initiativeService.findInitiativesForReminder()).thenThrow(new RuntimeException("db down"));
        ConsultationService consultationService = mock(ConsultationService.class);
        doThrow(new RuntimeException("db down")).when(consultationService).closeExpired();
        doThrow(new RuntimeException("db down")).when(initiativeService).autoCancelOverdue();

        CommunityScheduler scheduler = new CommunityScheduler(consultationService, initiativeService,
                mock(ApplicationEventPublisher.class));

        scheduler.sendReminders();
        scheduler.closeExpiredConsultations();
        scheduler.autoCancelUnderstaffed();
    }

    // ---------- CommunityParams + CommunityParamsService ----------

    @Test
    @DisplayName("Parametry: domyślne, nadpisania, odporność na śmieciowe wartości (WF-81)")
    void paramsDefaultsAndOverrides() {
        CommunityParams defaults = CommunityParams.defaults();
        assertEquals(72, defaults.consultationDurationHours());
        assertEquals(60, defaults.consultationApprovalPercent());

        CommunityParams overridden = CommunityParams.fromMap(Map.of(
                "consultationDurationHours", "48",
                "consultationQuorum", "7",
                "consultationQuorumBad", "abc"));
        assertEquals(48, overridden.consultationDurationHours());
        assertEquals(7, overridden.consultationQuorum());

        // niepoprawna liczba → wartość domyślna
        CommunityParams forgiving = CommunityParams.fromMap(Map.of("limitMessagesPerMinute", "nie-liczba"));
        assertEquals(10, forgiving.limitMessagesPerMinute());

        // null → domyślne
        CommunityParams fromNull = CommunityParams.fromMap(null);
        assertEquals(CommunityParams.defaults(), fromNull);

        // roundtrip
        assertEquals(overridden.consultationApprovalPercent(),
                CommunityParams.fromMap(overridden.toMap()).consultationApprovalPercent());
    }

    @Test
    @DisplayName("Parametry z bazy z walidacją zakresów (WF-81)")
    void paramsServiceUpdateValidates() {
        ConfigEntryRepository config = mock(ConfigEntryRepository.class);
        when(config.findAll()).thenReturn(List.of(new ConfigEntry("consultationDurationHours", "48")));
        CommunityParamsService paramsService = new CommunityParamsService(config);

        assertEquals(48, paramsService.get().consultationDurationHours());

        CommunityParams updated = paramsService.update(Map.of("consultationQuorum", "7"));
        assertEquals(7, updated.consultationQuorum());
        verify(config, org.mockito.Mockito.atLeastOnce()).save(any(ConfigEntry.class));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> paramsService.update(Map.of("consultationApprovalPercent", "10")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> paramsService.update(Map.of("consultationDurationHours", "0")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> paramsService.update(Map.of("consultationQuorum", "5000")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> paramsService.update(Map.of("initiativeMinLeadHours", "9999")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> paramsService.update(Map.of("safetyRulesVersion", " ")));
    }

    // ---------- ICalendarExporter ----------

    @Test
    @DisplayName("iCalendar: struktura VEVENT i escapowanie (WF-64)")
    void icsExportStructure() {
        Initiative initiative = new Initiative();
        initiative.setId(5L);
        initiative.setTitle("Sprzątanie; skwer, Rynek");
        initiative.setDescription("Zbieramy \\ worki\nw rękawicach");
        initiative.setMeetingPlace("Rynek; Wrocław");
        initiative.setStartsAt(LocalDateTime.of(2026, 6, 20, 10, 0));
        initiative.setDurationMinutes(180);

        String ics = pl.edu.pwr.io.community.initiative.ICalendarExporter.export(initiative);

        assertTrue(ics.contains("BEGIN:VCALENDAR"));
        assertTrue(ics.contains("BEGIN:VEVENT"));
        assertTrue(ics.contains("UID:initiative-5@aktywnyobywatel.pl"));
        assertTrue(ics.matches("(?s).*DTSTART:20260620T\\d{6}Z.*"));
        assertTrue(ics.matches("(?s).*DTEND:20260620T\\d{6}Z.*"));
        assertTrue(ics.contains("SUMMARY:Sprzątanie\\; skwer\\, Rynek"));
        assertFalse(ics.contains("\nDESCRIPTION:Zbieramy \\ worki"));
        assertTrue(ics.contains("END:VCALENDAR"));
    }
}
