package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.initiative.CompletionReportRepository;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;
import pl.edu.pwr.io.community.ParticipationAnswer;
import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.initiative.VerificationRepository;
import pl.edu.pwr.io.community.CommunityParams;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;
import pl.edu.pwr.io.events.InitiativeConfirmedEvent;
import pl.edu.pwr.io.events.InitiativeCreatedEvent;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Walidacja tworzenia inicjatyw (WF-52…WF-55) i przejścia POTWIERDZONA (WF-58).
 */
class InitiativeServiceValidationTest {

    private InitiativeRepository initiatives;
    private ParticipationRepository participations;
    private ConsultationRepository consultations;
    private SafetyAcceptanceRepository safetyAcceptances;
    private CommunityParamsService params;
    private ApplicationEventPublisher events;
    private UserDirectory userDirectory;
    private InitiativeService service;

    @BeforeEach
    void setUp() {
        initiatives = mock(InitiativeRepository.class);
        participations = mock(ParticipationRepository.class);
        consultations = mock(ConsultationRepository.class);
        safetyAcceptances = mock(SafetyAcceptanceRepository.class);
        params = mock(CommunityParamsService.class);
        events = mock(ApplicationEventPublisher.class);
        userDirectory = mock(UserDirectory.class);
        service = new InitiativeService(initiatives, participations,
                mock(CompletionReportRepository.class), mock(VerificationRepository.class),
                consultations, safetyAcceptances,
                mock(pl.edu.pwr.io.community.initiative.ResourceRepository.class),
                mock(pl.edu.pwr.io.community.initiative.PledgeRepository.class),
                params, events, userDirectory);
        when(params.get()).thenReturn(CommunityParams.defaults());
    }

    private Consultation approvedConsultation() {
        Consultation consultation = new Consultation();
        consultation.setComplaintId(10L);
        consultation.setResult(ConsultationResult.APPROVED);
        return consultation;
    }

    private LocalDateTime in24hPlus() {
        return LocalDateTime.now().plusHours(48);
    }

    @Test
    @DisplayName("Polityka IDENTITY_VERIFIED (Faza 2): organizator bez weryfikacji tożsamości → 403")
    void createFailsWithoutIdentityVerification() {
        Consultation consultation = approvedConsultation();
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        when(params.get()).thenReturn(CommunityParams.fromMap(
                java.util.Map.of("requireIdentityVerifiedInitiatives", "true")));
        when(userDirectory.isIdentityVerified(1L)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.create(10L, 1L, "Inicjatywa", "Opis",
                        LocalDateTime.now().plusDays(2), 120, 51.1, 17.0, "Punkt", 4, null));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatus());
        verify(initiatives, never()).save(any());
    }

    @Test
    @DisplayName("Brak konsultacji → CONFLICT (WF-52)")
    void createFailsWithoutQualification() {
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.create(
                10L, 1L, "Sprzątanie skweru", "opis", in24hPlus(), 120,
                51.1, 17.0, "Skwer", 4, null));
    }

    @Test
    @DisplayName("Sprzeciw instytucji blokuje tworzenie (WF-40)")
    void createFailsWhenBlockedByObjection() {
        Consultation consultation = approvedConsultation();
        consultation.setBlockedByObjection(true);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        assertThrows(BusinessException.class, () -> service.create(
                10L, 1L, "Sprzątanie skweru", "opis", in24hPlus(), 120,
                51.1, 17.0, "Skwer", 4, null));
    }

    @Test
    @DisplayName("Kwalifikacja bez aprobaty → CONFLICT (WF-52)")
    void createFailsWithoutApproval() {
        Consultation consultation = approvedConsultation();
        consultation.setResult(ConsultationResult.REJECTED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        assertThrows(BusinessException.class, () -> service.create(
                10L, 1L, "Sprzątanie skweru", "opis", in24hPlus(), 120,
                51.1, 17.0, "Skwer", 4, null));
    }

    @Test
    @DisplayName("Termin wcześniej niż 24 h → odrzucenie (WF-54)")
    void createFailsWhenTooEarly() {
        when(consultations.findByComplaintId(10L))
                .thenReturn(Optional.of(approvedConsultation()));
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.create(
                10L, 1L, "Sprzątanie skweru", "opis", LocalDateTime.now().plusHours(2), 120,
                51.1, 17.0, "Skwer", 4, null));
    }

    @Test
    @DisplayName("Poprawne utworzenie → ZBIERANIE_UCZESTNIKOW + zdarzenie (WF-52)")
    void createOkForAllowedCategory() {
        when(consultations.findByComplaintId(10L))
                .thenReturn(Optional.of(approvedConsultation()));
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.empty());
        when(initiatives.countByOrganizerIdAndCreatedAtAfter(any(), any())).thenReturn(0L);
        when(initiatives.save(any())).thenAnswer(inv -> inv.getArgument(0));

        InitiativeView created = service.create(
                10L, 1L, "Sprzątanie skweru", "opis", in24hPlus(), 120,
                51.1, 17.0, "Skwer", 4, null);

        assertEquals(InitiativeState.ZBIERANIE_UCZESTNIKOW.name(), created.state());
        ArgumentCaptor<InitiativeCreatedEvent> captor = ArgumentCaptor.forClass(InitiativeCreatedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertEquals(10L, captor.getValue().complaintId());
    }

    @Test
    @DisplayName("Deklaracja bez akceptacji zasad bezpieczeństwa → 428 (WF-55)")
    void declareRequiresSafetyAcceptance() {
        Initiative initiative = new Initiative();
        initiative.setId(5L);
        initiative.setComplaintId(10L);
        initiative.setMinParticipants(4);
        initiative.setStartsAt(LocalDateTime.now().plusDays(2));
        initiative.setState(InitiativeState.ZBIERANIE_UCZESTNIKOW);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));
        when(safetyAcceptances.existsByUserIdAndRulesVersion(eq(2L), any())).thenReturn(false);

        assertThrows(BusinessException.class,
                () -> service.declare(5L, 2L, ParticipationAnswer.YES));
    }

    @Test
    @DisplayName("Osiągnięcie minimum → POTWIERDZONA + zdarzenie (WF-58)")
    void reachingMinimumConfirmsInitiative() {
        Initiative initiative = new Initiative();
        initiative.setId(5L);
        initiative.setComplaintId(10L);
        initiative.setMinParticipants(1);
        initiative.setStartsAt(LocalDateTime.now().plusDays(2));
        initiative.setState(InitiativeState.ZBIERANIE_UCZESTNIKOW);
        when(initiatives.findById(5L)).thenReturn(Optional.of(initiative));
        when(safetyAcceptances.existsByUserIdAndRulesVersion(any(), any())).thenReturn(true);
        when(participations.findByInitiativeIdAndUserId(5L, 2L)).thenReturn(Optional.empty());
        // po zapisie deklaracji: 1 uczestnik „biorę udział”
        when(participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(5L, ParticipationAnswer.YES))
                .thenReturn(1L);
        when(participations.countByInitiativeIdAndAnswer(5L, ParticipationAnswer.YES)).thenReturn(1L);

        service.declare(5L, 2L, ParticipationAnswer.YES);

        ArgumentCaptor<InitiativeConfirmedEvent> captor =
                ArgumentCaptor.forClass(InitiativeConfirmedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertEquals(5L, captor.getValue().initiativeId());
        verify(initiatives).save(any());
    }
}
