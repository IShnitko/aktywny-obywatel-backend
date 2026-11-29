package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.consultation.ConsultationStatus;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;

import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;

import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.moderation.ContentReportRepository;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;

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
import static org.mockito.Mockito.when;

/** Zapytania modułu: WF-39, WF-53, WF-57, WF-72, WF-73, WF-74, WF-82. */
class CommunityQueryServiceTest {

    private ConsultationRepository consultations;
    private ConsultationVoteRepository votes;
    private InitiativeRepository initiatives;
    private ParticipationRepository participations;
    private CommunityQueryService service;

    @BeforeEach
    void setUp() {
        consultations = mock(ConsultationRepository.class);
        votes = mock(ConsultationVoteRepository.class);
        initiatives = mock(InitiativeRepository.class);
        participations = mock(ParticipationRepository.class);
        service = new CommunityQueryService(consultations, votes, initiatives, participations,
                mock(SafetyAcceptanceRepository.class), mock(DiscussionMessageRepository.class),
                mock(ContentReportRepository.class));
    }

    @Test
    @DisplayName("Brak konsultacji → status „BRAK_KONSULTACJI” (WF-39)")
    void qualificationWithoutConsultation() {
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.empty());
        CommunityQueryService.QualificationStatusDto dto = service.qualification(10L);
        assertEquals("BRAK_KONSULTACJI", dto.level());
        assertFalse(dto.blockedByObjection());
    }

    @Test
    @DisplayName("Kwalifikacja z wynikami głosowania i inicjatywą (WF-39)")
    void qualificationWithVotesAndInitiative() {
        Consultation consultation = new Consultation();
        consultation.setCategoryCode("cleaning");
        consultation.setStatus(ConsultationStatus.CLOSED);
        consultation.setResult(ConsultationResult.APPROVED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(consultation));
        when(votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.POSSIBLE_BY_RESIDENTS)).thenReturn(5L);
        when(votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.NEEDS_INSTITUTION)).thenReturn(1L);
        when(votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.NO_OPINION)).thenReturn(2L);

        Initiative active = new Initiative();
        active.setId(5L);
        active.setTitle("Sprzątanie skweru");
        active.setState(InitiativeState.POTWIERDZONA);
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.of(active));

        CommunityQueryService.QualificationStatusDto dto = service.qualification(10L);
        assertEquals(5, dto.votes().possible());
        assertEquals(2, dto.votes().noOpinion());
        assertEquals("Sprzątanie skweru", dto.initiative().title());
    }

    @Test
    @DisplayName("canCreateInitiative: tylko przy APPROVED i bez aktywnej inicjatywy (WF-52, WF-53)")
    void canCreateInitiativeRules() {
        Consultation approved = new Consultation();
        approved.setResult(ConsultationResult.APPROVED);
        when(consultations.findByComplaintId(10L)).thenReturn(Optional.of(approved));
        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any())).thenReturn(Optional.empty());
        assertTrue(service.canCreateInitiative(10L));

        when(initiatives.findFirstByComplaintIdAndStateIn(eq(10L), any()))
                .thenReturn(Optional.of(new Initiative()));
        assertFalse(service.canCreateInitiative(10L));

        Consultation rejected = new Consultation();
        rejected.setResult(ConsultationResult.REJECTED);
        when(consultations.findByComplaintId(11L)).thenReturn(Optional.of(rejected));
        assertFalse(service.canCreateInitiative(11L));
    }

    @Test
    @DisplayName("Filtry mapy: aktywna inicjatywa vs zakwalifikowane (WF-72)")
    void mapFilters() {
        Initiative upcoming = new Initiative();
        upcoming.setComplaintId(10L);
        upcoming.setStartsAt(LocalDateTime.now().plusDays(3));
        when(initiatives.findByStateInAndStartsAtAfter(any(), any())).thenReturn(List.of(upcoming));
        assertEquals(List.of(10L), service.complaintIdsForMapFilter("initiative"));

        Consultation approved = new Consultation();
        approved.setComplaintId(11L);
        approved.setStatus(ConsultationStatus.CLOSED);
        approved.setResult(ConsultationResult.APPROVED);
        when(consultations.findByStatus(ConsultationStatus.CLOSED)).thenReturn(List.of(approved));
        assertEquals(List.of(11L), service.complaintIdsForMapFilter("qualified"));

        assertThrows(BusinessException.class, () -> service.complaintIdsForMapFilter("bogus"));
    }

    @Test
    @DisplayName("Wyszukiwanie w promieniu odrzuca odległe inicjatywy (WF-73)")
    void radiusSearchFiltersDistance() {
        Initiative near = new Initiative();
        near.setStartsAt(LocalDateTime.now().plusDays(1));
        near.setLat(51.11); near.setLon(17.03); near.setMeetingPlace("Rynek");
        Initiative far = new Initiative();
        far.setStartsAt(LocalDateTime.now().plusDays(1));
        far.setLat(52.23); far.setLon(21.01); // Warszawa – poza promieniem 5 km od Wrocławia
        when(initiatives.findByStateInAndStartsAtAfter(any(), any())).thenReturn(List.of(near, far));

        List<InitiativeBrief> found = service.upcomingWithinRadius(51.11, 17.03, 5);
        assertEquals(1, found.size());
        assertEquals("Rynek", found.get(0).meetingPlace());
    }

    @Test
    @DisplayName("Wyniki ankiety: lista uczestników tylko dla zalogowanych (WF-57, WNF-33)")
    void participationSummaryPrivacy() {
        Participation going = new Participation(5L, 2L, ParticipationAnswer.YES);
        when(participations.countByInitiativeIdAndAnswer(5L, ParticipationAnswer.YES)).thenReturn(1L);
        when(participations.countByInitiativeIdAndAnswer(5L, ParticipationAnswer.MAYBE)).thenReturn(2L);
        when(participations.countByInitiativeIdAndAnswer(5L, ParticipationAnswer.NO)).thenReturn(3L);
        when(participations.findByInitiativeId(5L)).thenReturn(List.of(going));

        CommunityQueryService.ParticipationSummary forGuest = service.participationSummary(5L, false);
        assertEquals(0, forGuest.participants().size());

        CommunityQueryService.ParticipationSummary forUser = service.participationSummary(5L, true);
        assertEquals(1, forUser.participants().size());
        assertEquals(2L, forUser.participants().get(0).userId());
    }

    @Test
    @DisplayName("Moje inicjatywy: organizowane + z udziałem (WF-74)")
    void myInitiativesMapping() {
        Initiative organized = new Initiative();
        organized.setId(1L);
        organized.setComplaintId(10L);
        when(initiatives.findByOrganizerId(1L)).thenReturn(List.of(organized));
        Participation mine = new Participation(2L, 1L, ParticipationAnswer.YES);
        when(participations.findByUserId(1L)).thenReturn(List.of(mine));
        Initiative joined = new Initiative();
        joined.setId(2L);
        joined.setComplaintId(11L);
        when(initiatives.findAllById(List.of(2L))).thenReturn(List.of(joined));

        CommunityQueryService.MyInitiatives result = service.myInitiatives(1L);
        assertEquals(1, result.organized().size());
        assertEquals(1, result.participated().size());
        assertEquals(2L, result.participated().get(0).id());
    }
}
