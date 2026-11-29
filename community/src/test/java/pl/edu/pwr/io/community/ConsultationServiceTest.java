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
import pl.edu.pwr.io.community.consultation.ConsultationStatus;
import pl.edu.pwr.io.community.consultation.ConsultationVote;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;
import pl.edu.pwr.io.community.VoteOption;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.message.MessageType;
import pl.edu.pwr.io.community.policy.CategoryPolicy;
import pl.edu.pwr.io.community.policy.CategoryPolicyRepository;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ConsultationCompletedEvent;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Kwalifikacja problemu: start, głosowanie, zamykanie, sprzeciw (WF-35…WF-41). */
class ConsultationServiceTest {

    private ConsultationRepository consultations;
    private ConsultationVoteRepository votes;
    private CategoryPolicyRepository policies;
    private CommunityParamsService params;
    private DiscussionMessageRepository messages;
    private ApplicationEventPublisher events;
    private UserDirectory userDirectory;
    private ConsultationService service;

    @BeforeEach
    void setUp() {
        consultations = mock(ConsultationRepository.class);
        votes = mock(ConsultationVoteRepository.class);
        policies = mock(CategoryPolicyRepository.class);
        params = mock(CommunityParamsService.class);
        messages = mock(DiscussionMessageRepository.class);
        events = mock(ApplicationEventPublisher.class);
        userDirectory = mock(UserDirectory.class);
        service = new ConsultationService(consultations, votes, policies, params, messages, events, userDirectory);
        when(params.get()).thenReturn(pl.edu.pwr.io.community.CommunityParams.defaults());
    }

    private ComplaintCreatedEvent createdEvent(String category) {
        return new ComplaintCreatedEvent(10L, 7L, category, "ul. Testowa 1", false);
    }

    @Test
    @DisplayName("Kategoria wykluczona → brak konsultacji (WF-35)")
    void excludedCategoryStartsNothing() {
        when(policies.findById("roads")).thenReturn(Optional.of(new CategoryPolicy("roads", SelfOrganizationLevel.EXCLUDED)));
        service.startForComplaint(createdEvent("roads"));
        verify(consultations, never()).save(any());
    }

    @Test
    @DisplayName("Kategoria dozwolona → konsultacja OPEN z zamknięciem po 72 h (WF-35)")
    void allowedCategoryStartsOpenConsultation() {
        when(policies.findById("cleaning")).thenReturn(Optional.of(new CategoryPolicy("cleaning", SelfOrganizationLevel.ALLOWED)));
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.empty());

        service.startForComplaint(createdEvent("cleaning"));

        ArgumentCaptor<Consultation> captor = ArgumentCaptor.forClass(Consultation.class);
        verify(consultations).save(captor.capture());
        Consultation saved = captor.getValue();
        assertEquals(ConsultationStatus.OPEN, saved.getStatus());
        assertEquals(7L, saved.getComplaintAuthorId());
        assertNotNull(saved.getClosesAt());
        assertTrue(saved.getClosesAt().isAfter(LocalDateTime.now().plusHours(71)));
        verify(messages).save(any());
    }

    @Test
    @DisplayName("Kategoria warunkowa MODERATOR_DECISION → WAITING_POLICY (WF-38)")
    void moderatorDecisionCategoryWaits() {
        when(policies.findById("other")).thenReturn(Optional.of(new CategoryPolicy("other", SelfOrganizationLevel.MODERATOR_DECISION)));
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.empty());

        service.startForComplaint(createdEvent("other"));

        ArgumentCaptor<Consultation> captor = ArgumentCaptor.forClass(Consultation.class);
        verify(consultations).save(captor.capture());
        assertEquals(ConsultationStatus.WAITING_POLICY, captor.getValue().getStatus());
        assertNull(captor.getValue().getClosesAt());
    }

    @Test
    @DisplayName("Idempotencja: konsultacja już istnieje → brak drugiej (WNF-21)")
    void startIsIdempotent() {
        when(policies.findById("cleaning")).thenReturn(Optional.of(new CategoryPolicy("cleaning", SelfOrganizationLevel.ALLOWED)));
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(new Consultation()));

        service.startForComplaint(createdEvent("cleaning"));
        verify(consultations, never()).save(any());
    }

    @Test
    @DisplayName("Głos przy zamkniętej konsultacji → 409 (WF-36)")
    void voteRejectedWhenClosed() {
        Consultation consultation = new Consultation();
        consultation.setStatus(ConsultationStatus.CLOSED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.vote(10L, 1L, VoteOption.POSSIBLE_BY_RESIDENTS));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    @DisplayName("Polityka IDENTITY_VERIFIED (Faza 2): głos bez weryfikacji tożsamości → 403")
    void voteRejectedWithoutIdentityVerification() {
        Consultation consultation = new Consultation();
        consultation.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        when(params.get()).thenReturn(pl.edu.pwr.io.community.CommunityParams.fromMap(
                Map.of("requireIdentityVerifiedVotes", "true")));
        when(userDirectory.isIdentityVerified(1L)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.vote(10L, 1L, VoteOption.POSSIBLE_BY_RESIDENTS));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verify(votes, never()).save(any());
    }

    @Test
    @DisplayName("Polityka IDENTITY_VERIFIED (Faza 2): konto zweryfikowane głosuje normalnie")
    void voteAllowedWithIdentityVerification() {
        Consultation consultation = new Consultation();
        consultation.setId(1L);
        consultation.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        when(params.get()).thenReturn(pl.edu.pwr.io.community.CommunityParams.fromMap(
                Map.of("requireIdentityVerifiedVotes", "true")));
        when(userDirectory.isIdentityVerified(1L)).thenReturn(true);
        when(votes.findByConsultationIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        service.vote(10L, 1L, VoteOption.POSSIBLE_BY_RESIDENTS);
        verify(votes).save(any());
    }

    @Test
    @DisplayName("Zmiana głosu do zamknięcia – aktualizacja zamiast duplikatu (WF-36, WNF-21)")
    void voteChangeUpdatesExisting() {
        Consultation consultation = new Consultation();
        consultation.setId(1L);
        consultation.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        ConsultationVote existing = new ConsultationVote(1L, 2L, VoteOption.NO_OPINION);
        when(votes.findByConsultationIdAndUserId(1L, 2L)).thenReturn(Optional.of(existing));

        service.vote(10L, 2L, VoteOption.POSSIBLE_BY_RESIDENTS);

        assertEquals(VoteOption.POSSIBLE_BY_RESIDENTS, existing.getOption());
        verify(votes).save(existing);
    }

    @Test
    @DisplayName("Zamknięcie konsultacji → wynik + zdarzenie + wiadomość (WF-37)")
    void closePublishesResult() {
        Consultation consultation = new Consultation();
        consultation.setId(1L);
        consultation.setComplaintId(10L);
        consultation.setStatus(ConsultationStatus.OPEN);
        consultation.setPolicyLevel(SelfOrganizationLevel.ALLOWED);
        when(votes.findByConsultationId(1L)).thenReturn(List.of(
                new ConsultationVote(1L, 1L, VoteOption.POSSIBLE_BY_RESIDENTS),
                new ConsultationVote(1L, 2L, VoteOption.POSSIBLE_BY_RESIDENTS),
                new ConsultationVote(1L, 3L, VoteOption.POSSIBLE_BY_RESIDENTS),
                new ConsultationVote(1L, 4L, VoteOption.NEEDS_INSTITUTION),
                new ConsultationVote(1L, 5L, VoteOption.NEEDS_INSTITUTION)));

        service.closeConsultation(consultation);

        assertEquals(ConsultationStatus.CLOSED, consultation.getStatus());
        assertEquals(ConsultationResult.APPROVED, consultation.getResult());
        ArgumentCaptor<ConsultationCompletedEvent> captor =
                ArgumentCaptor.forClass(ConsultationCompletedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertTrue(captor.getValue().approved());
        verify(messages).save(any());
    }

    @Test
    @DisplayName("RESOLVED zgłoszenia → anulowanie otwartej konsultacji (WF-37)")
    void resolvedComplaintCancelsConsultation() {
        Consultation consultation = new Consultation();
        consultation.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        service.cancelForComplaint(10L);

        assertEquals(ConsultationStatus.CANCELLED, consultation.getStatus());
        assertEquals(ConsultationResult.CANCELLED, consultation.getResult());
    }

    @Test
    @DisplayName("Sprzeciw instytucji: blokada i anulowanie (WF-40)")
    void objectionBlocksAndCancels() {
        Consultation consultation = new Consultation();
        consultation.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        service.blockByObjection(10L, "Planowana rewitalizacja");

        assertTrue(consultation.isBlockedByObjection());
        assertEquals(ConsultationStatus.CANCELLED, consultation.getStatus());
    }

    @Test
    @DisplayName("Akceptacja moderatora tylko dla AWAITING_MODERATOR (WF-38)")
    void acceptRequiresAwaitingModerator() {
        Consultation consultation = new Consultation();
        consultation.setResult(ConsultationResult.REJECTED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));

        assertThrows(BusinessException.class, () -> service.acceptQualification(10L, 9L));
    }

    @Test
    @DisplayName("Zamknięcie przeterminowanych konsultacji (WF-37, zadanie okresowe)")
    void closeExpiredProcessesOnlyExpired() {
        Consultation expired = new Consultation();
        expired.setId(1L);
        expired.setStatus(ConsultationStatus.OPEN);
        when(consultations.findByStatusAndClosesAtBefore(eq(ConsultationStatus.OPEN), any()))
                .thenReturn(List.of(expired));
        when(votes.findByConsultationId(1L)).thenReturn(List.of());

        service.closeExpired();

        assertEquals(ConsultationStatus.CLOSED, expired.getStatus());
        assertEquals(ConsultationResult.REJECTED, expired.getResult());
    }
}
