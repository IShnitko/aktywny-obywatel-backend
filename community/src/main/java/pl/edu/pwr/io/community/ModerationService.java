package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import pl.edu.pwr.io.community.UserDirectory;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Moderacja treści (WF-75…WF-79): zgłoszenia nadużyć, automatyczne ukrywanie po
 * trzech zgłoszeniach, kolejka moderatora, blokady i dziennik działań.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ModerationService {

    private static final int AUTO_HIDE_THRESHOLD = 3;

    private final ContentReportRepository reports;
    private final DiscussionMessageRepository messages;
    private final CommunityBanRepository bans;
    private final ModerationActionRepository actions;
    private final CommunityParamsService params;
    private final DiscussionService discussionService;
    private final UserDirectory users;

    /** Zgłoszenie wiadomości lub inicjatywy (WF-75) z limitem 20 zgłoszeń/dobę (WNF-29). */
    public void reportContent(Long reporterId, pl.edu.pwr.io.community.ReportTarget target,
                              Long messageId, Long initiativeId, String reason) {
        discussionService.assertCanWrite(reporterId);
        long lastDay = reports.countByReporterIdAndCreatedAtAfter(reporterId, LocalDateTime.now().minusDays(1));
        if (lastDay >= params.get().limitReportsPerDay()) {
            throw new BusinessException("Osiągnięto dzienny limit zgłoszeń treści", HttpStatus.TOO_MANY_REQUESTS);
        }

        ContentReport report = new ContentReport();
        report.setReporterId(reporterId);
        report.setTarget(target);
        report.setMessageId(messageId);
        report.setInitiativeId(initiativeId);
        report.setReason(reason);
        reports.save(report);

        if (target == pl.edu.pwr.io.community.ReportTarget.MESSAGE && messageId != null) {
            long distinct = reports.countDistinctReportersForMessage(messageId);
            if (distinct >= AUTO_HIDE_THRESHOLD) {
                messages.findById(messageId).ifPresent(message -> message.setHidden(true));
            }
        }
    }

    /** Kolejka zgłoszonych treści oczekujących na decyzję (WF-77) — wzbogacona
     *  o treść wiadomości, autora, zgłoszenie nadrzędne i licznik powtórnych zgłoszeń. */
    @Transactional(readOnly = true)
    public List<ContentReportDto> queue() {
        return reports.findByStatusOrderByCreatedAtDesc(ContentReport.ReportStatus.PENDING).stream()
                .map(this::toDto)
                .toList();
    }

    /** Decyzja moderatora: przywróć, ukryj lub usuń treść; zapis w dzienniku (WF-77, WF-79). */
    public void resolveReport(Long reportId, Long moderatorId, String action, String note) {
        ContentReport report = reports.findById(reportId)
                .orElseThrow(() -> BusinessException.notFound("Zgłoszenie nie istnieje"));
        if (report.getStatus() == ContentReport.ReportStatus.RESOLVED) {
            throw new BusinessException("Zgłoszenie zostało już rozpatrzone", HttpStatus.CONFLICT);
        }

        switch (action) {
            case "RESTORE" -> {
                if (report.getMessageId() != null) {
                    messages.findById(report.getMessageId()).ifPresent(m -> m.setHidden(false));
                }
                logAction(moderatorId, ModerationAction.ActionType.RESTORE_MESSAGE, "message",
                        report.getMessageId(), note);
            }
            case "HIDE" -> {
                if (report.getMessageId() != null) {
                    messages.findById(report.getMessageId()).ifPresent(m -> m.setHidden(true));
                }
                logAction(moderatorId, ModerationAction.ActionType.HIDE_MESSAGE, "message",
                        report.getMessageId(), note);
            }
            case "DELETE" -> {
                if (report.getMessageId() != null) {
                    messages.findById(report.getMessageId()).ifPresent(DiscussionMessage::softDelete);
                }
                logAction(moderatorId, ModerationAction.ActionType.DELETE_MESSAGE, "message",
                        report.getMessageId(), note);
            }
            default -> throw new BusinessException("Nieznana akcja moderacyjna", HttpStatus.BAD_REQUEST);
        }

        report.setStatus(ContentReport.ReportStatus.RESOLVED);
        report.setDecidedAt(LocalDateTime.now());
        report.setDecidedBy(moderatorId);
        reports.save(report);
    }

    /** Blokada funkcji społecznościowych na czas lub bezterminowo (WF-78). */
    public void ban(Long userId, LocalDateTime until, String reason, Long moderatorId) {
        if (until != null && until.isBefore(LocalDateTime.now())) {
            throw new BusinessException("Data blokady musi być w przyszłości", HttpStatus.BAD_REQUEST);
        }
        CommunityBan ban = new CommunityBan();
        ban.setUserId(userId);
        ban.setUntil(until);
        ban.setReason(reason);
        ban.setCreatedBy(moderatorId);
        bans.save(ban);
        logAction(moderatorId, ModerationAction.ActionType.BAN_USER, "user", userId, reason);
    }

    /** Zdjęcie blokady przez moderatora/administratora. */
    public void unban(Long userId, Long moderatorId, String reason) {
        bans.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(ban -> {
            if (ban.isCurrentlyActive()) {
                ban.setUntil(LocalDateTime.now().minusSeconds(1));
                bans.save(ban);
            }
        });
        logAction(moderatorId, ModerationAction.ActionType.UNBAN_USER, "user", userId, reason);
    }

    /** Wpis do dziennika działań moderacyjnych (WF-79). */
    public void logAction(Long moderatorId, ModerationAction.ActionType action,
                          String targetType, Long targetId, String reason) {
        ModerationAction entry = new ModerationAction();
        entry.setModeratorId(moderatorId);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setReason(reason);
        actions.save(entry);
    }

    @Transactional(readOnly = true)
    public List<ModerationActionDto> actionLog() {
        return actions.findTop50ByOrderByPerformedAtDesc().stream()
                .map(a -> new ModerationActionDto(a.getId(), a.getModeratorId(),
                        a.getAction() == null ? null : a.getAction().name(),
                        a.getTargetType(), a.getTargetId(), a.getReason(), a.getPerformedAt()))
                .toList();
    }

    private ContentReportDto toDto(ContentReport report) {
        DiscussionMessage message = report.getMessageId() == null ? null
                : messages.findById(report.getMessageId()).orElse(null);
        Long complaintId = message == null ? null : message.getComplaintId();
        String content = message == null || message.isDeleted() || message.isHidden()
                ? (message == null ? null : message.getContent())
                : message.getContent();
        Long authorId = message == null ? null : message.getAuthorId();
        String authorName = null;
        if (authorId != null) {
            authorName = users.findById(authorId).map(users::displayName).orElse("Użytkownik usunięty");
        }
        Long count = report.getMessageId() == null ? null
                : reports.countDistinctReportersForMessage(report.getMessageId());
        return new ContentReportDto(report.getId(), report.getReporterId(),
                report.getTarget() == null ? null : report.getTarget().name(),
                report.getMessageId(), report.getInitiativeId(), report.getReason(),
                report.getStatus() == null ? null : report.getStatus().name(),
                report.getCreatedAt(), report.getDecidedAt(), report.getDecidedBy(),
                complaintId, content, authorId, authorName,
                message == null ? null : message.isHidden(),
                message == null ? null : message.isDeleted(),
                count);
    }

    /** Bezpośrednie ukrycie wiadomości przez moderatora (WF-76) — z wpisem w dzienniku. */
    public void hideMessage(Long messageId, Long moderatorId, String reason) {
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        message.setHidden(true);
        logAction(moderatorId, ModerationAction.ActionType.HIDE_MESSAGE, "message", messageId, reason);
    }

    /** Przywrócenie ukrytej wiadomości przez moderatora (WF-76). */
    public void showMessage(Long messageId, Long moderatorId, String reason) {
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        message.setHidden(false);
        logAction(moderatorId, ModerationAction.ActionType.RESTORE_MESSAGE, "message", messageId, reason);
    }

    @Transactional(readOnly = true)
    public boolean isBanned(Long userId) {
        return bans.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(CommunityBan::isCurrentlyActive)
                .orElse(false);
    }
}
