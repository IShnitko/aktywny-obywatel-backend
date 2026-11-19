package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.moderation.CommunityBan;
import pl.edu.pwr.io.community.moderation.CommunityBanRepository;
import pl.edu.pwr.io.community.moderation.ContentReport;
import pl.edu.pwr.io.community.moderation.ContentReportRepository;
import pl.edu.pwr.io.community.moderation.ModerationAction;
import pl.edu.pwr.io.community.moderation.ModerationActionRepository;

import pl.edu.pwr.io.community.support.CommunityParamsService;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Moderacja: zgłoszenia, auto-ukrywanie, decyzje, blokady, dziennik (WF-75…WF-79). */
class ModerationServiceTest {

    private ContentReportRepository reports;
    private DiscussionMessageRepository messages;
    private CommunityBanRepository bans;
    private ModerationActionRepository actions;
    private CommunityParamsService params;
    private DiscussionService discussionService;
    private ModerationService service;

    @BeforeEach
    void setUp() {
        reports = mock(ContentReportRepository.class);
        messages = mock(DiscussionMessageRepository.class);
        bans = mock(CommunityBanRepository.class);
        actions = mock(ModerationActionRepository.class);
        params = mock(CommunityParamsService.class);
        discussionService = mock(DiscussionService.class);
        service = new ModerationService(reports, messages, bans, actions, params, discussionService,
                org.mockito.Mockito.mock(pl.edu.pwr.io.community.UserDirectory.class));
        when(params.get()).thenReturn(CommunityParams.defaults());
    }

    @Test
    @DisplayName("Zgłoszenie treści zapisuje raport (WF-75)")
    void reportContentSavesReport() {
        service.reportContent(1L, ReportTarget.MESSAGE, 5L, null, "Obraźliwe");
        verify(reports).save(any(ContentReport.class));
    }

    @Test
    @DisplayName("Limit 20 zgłoszeń na dobę → 429 (WNF-29)")
    void reportRateLimit() {
        when(reports.countByReporterIdAndCreatedAtAfter(eq(1L), any())).thenReturn(20L);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reportContent(1L, ReportTarget.MESSAGE, 5L, null, "Spam"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
    }

    @Test
    @DisplayName("Trzej różni zgłaszający → treść ukryta automatycznie (WF-76)")
    void thirdDistinctReportHidesMessage() {
        DiscussionMessage message = new DiscussionMessage();
        message.setId(5L);
        message.setContent("wątpliwa treść");
        when(messages.findById(5L)).thenReturn(Optional.of(message));
        when(reports.countDistinctReportersForMessage(5L)).thenReturn(3L);

        service.reportContent(1L, ReportTarget.MESSAGE, 5L, null, "Nadużycie");

        assertTrue(message.isHidden());
    }

    @Test
    @DisplayName("Dwóch zgłaszających → jeszcze widoczna (WF-76)")
    void twoReportsKeepMessageVisible() {
        DiscussionMessage message = new DiscussionMessage();
        message.setId(5L);
        when(messages.findById(5L)).thenReturn(Optional.of(message));
        when(reports.countDistinctReportersForMessage(5L)).thenReturn(2L);

        service.reportContent(1L, ReportTarget.MESSAGE, 5L, null, "Nadużycie");

        assertFalse(message.isHidden());
    }

    @Test
    @DisplayName("Decyzja RESTORE przywraca wiadomość (WF-77)")
    void restoreDecision() {
        ContentReport report = new ContentReport();
        report.setId(1L);
        report.setMessageId(5L);
        when(reports.findById(1L)).thenReturn(Optional.of(report));
        DiscussionMessage message = new DiscussionMessage();
        message.setId(5L);
        when(messages.findById(5L)).thenReturn(Optional.of(message));

        service.resolveReport(1L, 9L, "RESTORE", "fałszywe zgłoszenie");

        assertFalse(message.isHidden());
        assertEquals(ContentReport.ReportStatus.RESOLVED, report.getStatus());
        verify(actions, atLeastOnce()).save(any(ModerationAction.class));
    }

    @Test
    @DisplayName("Decyzja DELETE usuwa logicznie; dwukrotne rozpatrzenie → 409 (WF-77)")
    void deleteDecisionAndDoubleResolve() {
        ContentReport report = new ContentReport();
        report.setId(1L);
        report.setMessageId(5L);
        when(reports.findById(1L)).thenReturn(Optional.of(report));
        DiscussionMessage message = new DiscussionMessage();
        message.setId(5L);
        message.setContent("treść");
        when(messages.findById(5L)).thenReturn(Optional.of(message));

        service.resolveReport(1L, 9L, "DELETE", "łamiie zasady");
        assertTrue(message.isDeleted());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resolveReport(1L, 9L, "RESTORE", "ponownie"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    @DisplayName("Nieznana akcja moderacyjna → 400 (WF-77)")
    void unknownActionRejected() {
        ContentReport report = new ContentReport();
        report.setId(1L);
        when(reports.findById(1L)).thenReturn(Optional.of(report));
        assertThrows(BusinessException.class, () -> service.resolveReport(1L, 9L, "EXPLODE", null));
    }

    @Test
    @DisplayName("Blokada bezterminowa i czasowa (WF-78)")
    void banStoresReasonAndExpiry() {
        service.ban(3L, null, "Naruszenie zasad", 9L);
        verify(bans).save(any(CommunityBan.class));

        assertThrows(BusinessException.class, () -> service.ban(3L, LocalDateTime.now().minusDays(1), "zła data", 9L));
    }

    @Test
    @DisplayName("isBanned rozpoznaje aktywną blokadę (WNF-30)")
    void isBannedCheck() {
        CommunityBan active = new CommunityBan();
        active.setUntil(LocalDateTime.now().plusHours(2));
        when(bans.findFirstByUserIdOrderByCreatedAtDesc(3L)).thenReturn(Optional.of(active));
        assertTrue(service.isBanned(3L));

        CommunityBan expired = new CommunityBan();
        expired.setUntil(LocalDateTime.now().minusHours(2));
        when(bans.findFirstByUserIdOrderByCreatedAtDesc(4L)).thenReturn(Optional.of(expired));
        assertFalse(service.isBanned(4L));
    }

    @Test
    @DisplayName("Unban wygasa aktywną blokadę (WF-78)")
    void unbanExpiresActiveBan() {
        CommunityBan active = new CommunityBan();
        active.setUserId(3L);
        active.setUntil(null);
        when(bans.findFirstByUserIdOrderByCreatedAtDesc(3L)).thenReturn(Optional.of(active));

        service.unban(3L, 9L, "Uzasadniona prośba");

        assertNotNull(active.getUntil());
        assertTrue(active.getUntil().isBefore(LocalDateTime.now()));
    }

}
