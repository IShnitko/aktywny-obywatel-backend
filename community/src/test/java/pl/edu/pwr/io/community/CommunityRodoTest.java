package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import pl.edu.pwr.io.community.consultation.ConsultationVote;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;
import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.message.MessageType;
import pl.edu.pwr.io.community.moderation.ContentReport;
import pl.edu.pwr.io.community.moderation.ContentReportRepository;
import pl.edu.pwr.io.community.support.SafetyAcceptance;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RODO (Faza 4): eksport danych użytkownika (art. 20) z modułu community
 * oraz wycofanie udziału w nadchodzących inicjatach przy usuwaniu konta.
 */
@DisplayName("RODO: eksport danych i wycofanie przyszłych udziałów (Faza 4)")
class CommunityRodoTest {

    private InitiativeRepository initiatives;
    private ParticipationRepository participations;
    private ConsultationVoteRepository votes;
    private SafetyAcceptanceRepository safetyAcceptances;
    private DiscussionMessageRepository messages;
    private ContentReportRepository contentReports;
    private CommunityQueryService queryService;

    @BeforeEach
    void setUp() {
        initiatives = mock(InitiativeRepository.class);
        participations = mock(ParticipationRepository.class);
        votes = mock(ConsultationVoteRepository.class);
        safetyAcceptances = mock(SafetyAcceptanceRepository.class);
        messages = mock(DiscussionMessageRepository.class);
        contentReports = mock(ContentReportRepository.class);
        var consultations = mock(pl.edu.pwr.io.community.consultation.ConsultationRepository.class);
        queryService = new CommunityQueryService(consultations, votes, initiatives,
                participations, safetyAcceptances, messages, contentReports);
    }

    /* ===================== Eksport danych (art. 20) ===================== */

    @Test
    @DisplayName("Eksport obejmuje wiadomości, udziały, głosy, zgłoszenia nadużyć i akceptacje zasad")
    void exportsAllUserContent() {
        DiscussionMessage msg = new DiscussionMessage();
        msg.setId(11L);
        msg.setComplaintId(3L);
        msg.setAuthorId(7L);
        msg.setType(MessageType.USER);
        msg.setContent("Potwierdzam, problem występuje codziennie.");
        msg.setCreatedAt(LocalDateTime.now().minusDays(2));

        Participation participation = new Participation(5L, 7L, ParticipationAnswer.YES);
        participation.setWaitlisted(false);

        ConsultationVote vote = new ConsultationVote(9L, 7L, VoteOption.POSSIBLE_BY_RESIDENTS);

        ContentReport report = new ContentReport();
        report.setId(21L);
        report.setReporterId(7L);
        report.setTarget(ReportTarget.MESSAGE);
        report.setMessageId(11L);
        report.setReason("Spam");

        SafetyAcceptance acceptance = new SafetyAcceptance(7L, "2026.11");

        Initiative organized = new Initiative();
        organized.setId(5L);
        organized.setComplaintId(3L);
        organized.setOrganizerId(7L);
        organized.setTitle("Naprawa barierki");
        organized.setState(InitiativeState.POTWIERDZONA);
        organized.setStartsAt(LocalDateTime.now().plusDays(3));

        when(messages.findByAuthorId(7L)).thenReturn(List.of(msg));
        when(participations.findByUserId(7L)).thenReturn(List.of(participation));
        when(votes.findByUserId(7L)).thenReturn(List.of(vote));
        when(contentReports.findByReporterId(7L)).thenReturn(List.of(report));
        when(safetyAcceptances.findByUserId(7L)).thenReturn(List.of(acceptance));
        when(initiatives.findByOrganizerId(7L)).thenReturn(List.of(organized));

        CommunityQueryService.UserDataExport export = queryService.exportUserData(7L);

        assertEquals(1, export.messages().size());
        assertEquals("Potwierdzam, problem występuje codziennie.", export.messages().get(0).content());
        assertEquals("USER", export.messages().get(0).type());
        assertEquals(1, export.participations().size());
        assertEquals("YES", export.participations().get(0).answer());
        assertEquals(1, export.consultationVotes().size());
        assertEquals("POSSIBLE_BY_RESIDENTS", export.consultationVotes().get(0).option());
        assertEquals(1, export.contentReports().size());
        assertEquals("Spam", export.contentReports().get(0).reason());
        assertEquals("2026.11", export.safetyAcceptances().get(0).rulesVersion());
        assertEquals(1, export.organizedInitiatives().size());
        assertEquals("Naprawa barierki", export.organizedInitiatives().get(0).title());
    }

    @Test
    @DisplayName("Wiadomości usunięte logicznie eksportują się bez treści (już nie istnieje)")
    void deletedMessagesExportWithoutContent() {
        DiscussionMessage deleted = new DiscussionMessage();
        deleted.setId(12L);
        deleted.setComplaintId(3L);
        deleted.setAuthorId(7L);
        deleted.setType(MessageType.USER);
        deleted.setContent("will-be-removed");
        deleted.softDelete();
        when(messages.findByAuthorId(7L)).thenReturn(List.of(deleted));

        CommunityQueryService.UserDataExport export = queryService.exportUserData(7L);

        assertNull(export.messages().get(0).content());
        assertTrue(export.messages().get(0).deleted());
    }

    /* ===================== Wycofanie przyszłych udziałów (art. 17) ===================== */

    @Test
    @DisplayName("Wycofanie: przyszłe deklaracje usunięte, przeszłe zachowane")
    void withdrawsOnlyFutureParticipations() {
        Initiative future = new Initiative();
        future.setId(5L);
        future.setStartsAt(LocalDateTime.now().plusDays(2));
        Initiative past = new Initiative();
        past.setId(6L);
        past.setStartsAt(LocalDateTime.now().minusDays(2));

        Participation futureDecl = new Participation(5L, 7L, ParticipationAnswer.YES);
        futureDecl.setWaitlisted(true); // rezerwowa — brak promocji z listy
        Participation pastDecl = new Participation(6L, 7L, ParticipationAnswer.YES);

        when(participations.findByUserId(7L)).thenReturn(List.of(futureDecl, pastDecl));
        when(initiatives.findById(5L)).thenReturn(Optional.of(future));
        when(initiatives.findById(6L)).thenReturn(Optional.of(past));

        int removed = newInitiativeService().withdrawFutureParticipations(7L);

        assertEquals(1, removed);
        verify(participations).delete(futureDecl);
        verify(participations, never()).delete(pastDecl);
    }

    @Test
    @DisplayName("Wycofanie potwierdzonego udziału zwolnia miejsce z listy rezerwowej")
    void withdrawingConfirmedParticipationPromotesWaitlist() {
        Initiative future = new Initiative();
        future.setId(5L);
        future.setStartsAt(LocalDateTime.now().plusDays(2));
        future.setMinParticipants(1);
        future.setMaxParticipants(3);
        Participation confirmed = new Participation(5L, 7L, ParticipationAnswer.YES);
        confirmed.setWaitlisted(false);
        confirmed.setNeedsReconfirm(false);

        when(participations.findByUserId(7L)).thenReturn(List.of(confirmed));
        when(initiatives.findById(5L)).thenReturn(Optional.of(future));
        when(participations.countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(
                5L, ParticipationAnswer.YES)).thenReturn(2L);
        Participation waiting = new Participation(5L, 8L, ParticipationAnswer.YES);
        waiting.setWaitlisted(true);
        when(participations.findByInitiativeIdAndAnswerOrderByDeclaredAtAsc(5L, ParticipationAnswer.YES))
                .thenReturn(List.of(confirmed, waiting));

        newInitiativeService().withdrawFutureParticipations(7L);

        verify(participations).delete(confirmed);
        verify(participations).save(any(Participation.class));
    }

    @Test
    @DisplayName("Konto zanonimizowane prezentuje się jako „Użytkownik usunięty”")
    void anonymizedUserViewIsDeleted() {
        UserDirectory.UserView view =
                new UserDirectory.UserView(7L, null, null, false, true);
        UserDirectory directory = new UserDirectory() {
            @Override
            public Optional<UserView> findById(Long userId) {
                return Optional.empty();
            }

            @Override
            public java.util.Map<Long, UserView> findByIds(List<Long> userIds) {
                return java.util.Map.of();
            }
        };
        assertEquals("Użytkownik usunięty", directory.displayName(view));
        assertFalse(directory.displayName(view).isBlank());
    }

    /** Konstrukcja serwisu z mockami (jak w istniejących testach cyklu życia). */
    private InitiativeService newInitiativeService() {
        return new InitiativeService(
                initiatives,
                participations,
                mock(pl.edu.pwr.io.community.initiative.CompletionReportRepository.class),
                mock(pl.edu.pwr.io.community.initiative.VerificationRepository.class),
                mock(pl.edu.pwr.io.community.consultation.ConsultationRepository.class),
                safetyAcceptances,
                mock(pl.edu.pwr.io.community.initiative.ResourceRepository.class),
                mock(pl.edu.pwr.io.community.initiative.PledgeRepository.class),
                Mockito.mock(CommunityParamsService.class),
                mock(org.springframework.context.ApplicationEventPublisher.class),
                mock(UserDirectory.class));
    }
}
