package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.consultation.ConsultationStatus;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;

import pl.edu.pwr.io.community.initiative.CompletionReport;
import pl.edu.pwr.io.community.initiative.CompletionReportRepository;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;
import pl.edu.pwr.io.community.initiative.Pledge;
import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.initiative.PledgeRepository;
import pl.edu.pwr.io.community.initiative.Resource;
import pl.edu.pwr.io.community.initiative.ResourceRepository;
import pl.edu.pwr.io.community.initiative.VerificationRepository;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.moderation.CommunityBanRepository;
import pl.edu.pwr.io.community.moderation.ContentReport;
import pl.edu.pwr.io.community.moderation.ContentReportRepository;
import pl.edu.pwr.io.community.moderation.ModerationAction;
import pl.edu.pwr.io.community.moderation.ModerationActionRepository;
import pl.edu.pwr.io.community.policy.CategoryPolicy;
import pl.edu.pwr.io.community.policy.CategoryPolicyRepository;


import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;
import pl.edu.pwr.io.events.ConsultationCompletedEvent;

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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Uzupełnienie pokrycia: WF-38/41 (decyzje), WF-49 (przypinanie), WF-77/79 (kolejka, dziennik). */
class ServicesCompletionTest {

    private ConsultationRepository consultations;
    private ConsultationVoteRepository votes;
    private CategoryPolicyRepository policies;
    private CommunityParamsService params;
    private ApplicationEventPublisher events;
    private ConsultationService consultationService;

    @BeforeEach
    void setUp() {
        consultations = mock(ConsultationRepository.class);
        votes = mock(ConsultationVoteRepository.class);
        policies = mock(CategoryPolicyRepository.class);
        params = mock(CommunityParamsService.class);
        events = mock(ApplicationEventPublisher.class);
        consultationService = new ConsultationService(consultations, votes, policies, params,
                mock(pl.edu.pwr.io.community.message.DiscussionMessageRepository.class), events,
                mock(UserDirectory.class));
        when(params.get()).thenReturn(CommunityParams.defaults());
    }

    private Consultation consultation(ConsultationStatus status, ConsultationResult result) {
        Consultation consultation = new Consultation();
        consultation.setComplaintId(10L);
        consultation.setStatus(status);
        consultation.setResult(result);
        return consultation;
    }

    @Test
    @DisplayName("Akceptacja kwalifikacji AWAITING_MODERATOR → APPROVED (WF-38)")
    void acceptQualificationHappyPath() {
        Consultation consultation = consultation(ConsultationStatus.CLOSED, ConsultationResult.AWAITING_MODERATOR);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        consultationService.acceptQualification(10L, 9L);

        assertEquals(ConsultationResult.APPROVED, consultation.getResult());
    }

    @Test
    @DisplayName("Ręczna zmiana wyniku przez moderatora (WF-41)")
    void overrideResultHappyPath() {
        Consultation consultation = consultation(ConsultationStatus.CLOSED, ConsultationResult.REJECTED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        consultationService.overrideResult(10L, true, 9L, "Uzasadnienie");

        assertEquals(ConsultationResult.APPROVED, consultation.getResult());
    }

    @Test
    @DisplayName("Zmiana wyniku przy anulowanej konsultacji → 409 (WF-41)")
    void overrideOnCancelledRejected() {
        when(consultations.findByComplaintId(10L))
                .thenReturn(Optional.of(consultation(ConsultationStatus.CANCELLED, ConsultationResult.CANCELLED)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.overrideResult(10L, false, 9L, "powód"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    @DisplayName("Decyzja o poziomie: EXCLUDED anuluje, ALLOWED otwiera (WF-38)")
    void decideLevelOpensOrCancels() {
        Consultation waiting = consultation(ConsultationStatus.WAITING_POLICY, ConsultationResult.PENDING);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(waiting));
        consultationService.decideLevel(10L, SelfOrganizationLevel.EXCLUDED);
        assertEquals(ConsultationStatus.CANCELLED, waiting.getStatus());

        Consultation waiting2 = consultation(ConsultationStatus.WAITING_POLICY, ConsultationResult.PENDING);
        when(consultations.findByComplaintId(11L)).thenReturn(Optional.of(waiting2));
        consultationService.decideLevel(11L, SelfOrganizationLevel.ALLOWED);
        assertEquals(ConsultationStatus.OPEN, waiting2.getStatus());
        assertTrue(waiting2.getClosesAt().isAfter(LocalDateTime.now()));
    }

    @Test
    @DisplayName("Przypięcie wiadomości odkleja poprzednią (WF-49)")
    void pinUnpinsPrevious() {
        DiscussionMessageRepository messages = mock(pl.edu.pwr.io.community.message.DiscussionMessageRepository.class);
        DiscussionService discussionService = new DiscussionService(messages,
                mock(CommunityBanRepository.class), mock(UserDirectory.class), params,
                mock(pl.edu.pwr.io.community.DiscussionBroadcaster.class));
        when(messages.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DiscussionMessage oldPinned = new DiscussionMessage();
        oldPinned.setId(1L);
        oldPinned.setComplaintId(10L);
        oldPinned.setPinned(true);
        DiscussionMessage newOne = new DiscussionMessage();
        newOne.setId(2L);
        newOne.setComplaintId(10L);
        when(messages.findById(2L)).thenReturn(Optional.of(newOne));
        when(messages.findByComplaintIdAndPinnedTrue(10L)).thenReturn(List.of(oldPinned));

        discussionService.pin(2L, 1L, true);

        assertFalse(oldPinned.isPinned());
        assertTrue(newOne.isPinned());
    }

    @Test
    @DisplayName("Wiadomość systemowa rozgłaszana do subskrybentów (WF-50, WF-44)")
    void systemMessageBroadcasts() {
        DiscussionMessageRepository messages = mock(pl.edu.pwr.io.community.message.DiscussionMessageRepository.class);
        pl.edu.pwr.io.community.DiscussionBroadcaster broadcaster =
                mock(pl.edu.pwr.io.community.DiscussionBroadcaster.class);
        DiscussionService discussionService = new DiscussionService(messages,
                mock(CommunityBanRepository.class), mock(UserDirectory.class), params, broadcaster);
        when(messages.save(any())).thenAnswer(inv -> inv.getArgument(0));

        discussionService.postSystemMessage(10L, "Status zmieniony");
        verify(broadcaster).broadcast(any(pl.edu.pwr.io.community.MessageDto.class));
    }

    @Test
    @DisplayName("Kolejka moderacji i dziennik jako DTO (WF-77, WF-79)")
    void moderationQueueAndLogAsDtos() {
        ContentReportRepository reports = mock(ContentReportRepository.class);
        ModerationActionRepository actions = mock(ModerationActionRepository.class);
        ModerationService moderationService = new ModerationService(reports,
                mock(pl.edu.pwr.io.community.message.DiscussionMessageRepository.class),
                mock(CommunityBanRepository.class), actions, params,
                mock(DiscussionService.class),
                mock(pl.edu.pwr.io.community.UserDirectory.class));

        ContentReport report = new ContentReport();
        report.setId(1L);
        report.setReporterId(2L);
        when(reports.findByStatusOrderByCreatedAtDesc(ContentReport.ReportStatus.PENDING))
                .thenReturn(List.of(report));
        assertEquals(1, moderationService.queue().size());

        ModerationAction action = new ModerationAction();
        action.setId(3L);
        action.setModeratorId(9L);
        when(actions.findTop50ByOrderByPerformedAtDesc()).thenReturn(List.of(action));
        assertEquals(1, moderationService.actionLog().size());
    }

    @Test
    @DisplayName("Administracja: polityki, parametry, uzasadnienie obowiązkowe (WF-34, WF-41, WF-81)")
    void adminServiceOperations() {
        CategoryPolicyRepository policies = mock(CategoryPolicyRepository.class);
        ModerationActionRepository actions = mock(ModerationActionRepository.class);
        CommunityParamsService paramsService = mock(CommunityParamsService.class);
        when(paramsService.get()).thenReturn(CommunityParams.defaults());
        when(paramsService.update(any())).thenReturn(CommunityParams.defaults());
        ConsultationService consultationServiceMock = mock(ConsultationService.class);
        CommunityAdminService admin = new CommunityAdminService(policies, paramsService,
                consultationServiceMock, actions);

        when(policies.findById("cleaning")).thenReturn(Optional.empty());
        pl.edu.pwr.io.community.PolicyDto policy = admin.setPolicy("cleaning", SelfOrganizationLevel.ALLOWED, 1L);
        assertEquals("cleaning", policy.categoryCode());

        when(policies.findAll()).thenReturn(List.of(new CategoryPolicy("cleaning", SelfOrganizationLevel.ALLOWED)));
        assertEquals(1, admin.listPolicies().size());

        admin.acceptQualification(10L, 9L);
        verify(consultationServiceMock).acceptQualification(10L, 9L);

        admin.decideLevel(10L, SelfOrganizationLevel.CONDITIONAL, 9L);
        verify(consultationServiceMock).decideLevel(10L, SelfOrganizationLevel.CONDITIONAL);

        assertThrows(IllegalArgumentException.class,
                () -> admin.overrideQualification(10L, true, " ", 9L));
        admin.overrideQualification(10L, false, "Uzasadnienie zmiany", 9L);
        verify(consultationServiceMock).overrideResult(10L, false, 9L, "Uzasadnienie zmiany");
    }

    @Test
    @DisplayName("Inicjatywa: podgląd, kalendarz, lista organizatora (WF-64, WF-74)")
    void initiativeViewsAndCalendar() {
        InitiativeRepository initiatives = mock(InitiativeRepository.class);
        ParticipationRepository participations = mock(ParticipationRepository.class);
        ResourceRepository resources = mock(ResourceRepository.class);
        PledgeRepository pledges = mock(PledgeRepository.class);
        InitiativeService service = new InitiativeService(initiatives, participations,
                mock(CompletionReportRepository.class), mock(VerificationRepository.class),
                consultations, mock(SafetyAcceptanceRepository.class), resources, pledges,
                params, events, mock(UserDirectory.class));

        Initiative initiative = new Initiative();
        initiative.setId(5L);
        initiative.setComplaintId(10L);
        initiative.setOrganizerId(1L);
        initiative.setTitle("Akcja");
        initiative.setStartsAt(LocalDateTime.now().plusDays(3));
        initiative.setMinParticipants(2);
        initiative.setState(InitiativeState.POTWIERDZONA);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));
        when(initiatives.findByOrganizerId(1L)).thenReturn(List.of(initiative));
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.of(initiative));
        when(initiatives.findByComplaintIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(initiative));
        when(participations.findByInitiativeId(5L)).thenReturn(List.of(new Participation(5L, 2L, ParticipationAnswer.YES)));

        InitiativeView view = service.getPublic(5L);
        assertEquals("Akcja", view.title());
        assertEquals("POTWIERDZONA", view.state());

        assertTrue(service.calendarFor(5L).contains("BEGIN:VEVENT"));
        assertTrue(service.organizesActive(10L, 1L));
        assertEquals(1, service.forComplaint(10L).size());
        assertEquals(List.of(2L), service.goingParticipants(5L)); // идентификаторы пользователей
        assertEquals(0, service.findAwaitingVerificationOver7Days().size());

        Resource resource = new Resource(5L, "Worki", 10);
        resource.setId(5L);
        when(resources.findByInitiativeId(5L)).thenReturn(List.of(resource));
        when(pledges.findByResourceIdIn(List.of(5L))).thenReturn(List.of(new Pledge(5L, 2L, 3)));
        InitiativeService.ResourceWithPledges summary = service.resourcesWithPledges(5L).get(0);
        assertEquals(1, summary.pledges().size());
        assertEquals(3, summary.pledges().get(0).quantity());
    }
}
