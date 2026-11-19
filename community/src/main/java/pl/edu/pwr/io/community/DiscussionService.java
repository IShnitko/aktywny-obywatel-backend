package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.DiscussionBroadcaster;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.MessageDto;
import pl.edu.pwr.io.community.message.MessageType;
import pl.edu.pwr.io.community.moderation.CommunityBan;
import pl.edu.pwr.io.community.moderation.CommunityBanRepository;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.UserDirectory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Publiczna dyskusja zgłoszenia (WF-42…WF-51): wysyłanie wiadomości z limitem
 * szybkości (WNF-29), stronicowanie kursorowe (WF-45), edycja do 15 minut (WF-46),
 * usuwanie logiczne (WF-47), odpowiedzi (WF-48), przypinanie przez organizatora (WF-49),
 * prezentacja autora jako „Imię N.” (WF-51, WNF-32).
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class DiscussionService {

    private static final int PAGE_SIZE = 30;
    private static final int EDIT_WINDOW_MINUTES = 15;

    private final DiscussionMessageRepository messages;
    private final CommunityBanRepository bans;
    private final UserDirectory users;
    private final CommunityParamsService params;
    private final DiscussionBroadcaster broadcaster;

    /** Wejście: tylko konta zweryfikowane i niezablokowane (WNF-30). */
    public void assertCanWrite(Long userId) {
        if (userId == null) {
            throw new BusinessException("Operacja wymaga zalogowania", HttpStatus.UNAUTHORIZED);
        }
        bans.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .filter(CommunityBan::isCurrentlyActive)
                .ifPresent(ban -> {
                    throw new BusinessException("Dostęp do funkcji społecznościowych został zablokowany",
                            HttpStatus.FORBIDDEN);
                });
    }

    /** Publikacja wiadomości mieszkańca (WF-43) z limitem 10 wiadomości/min (WNF-29). */
    public MessageDto postMessage(Long complaintId, Long authorId, String content, Long replyToId) {
        assertCanWrite(authorId);
        long sentLastMinute = messages.countByAuthorIdAndCreatedAtAfter(authorId, LocalDateTime.now().minusMinutes(1));
        if (sentLastMinute >= params.get().limitMessagesPerMinute()) {
            throw new BusinessException("Osiągnięto limit wiadomości – spróbuj za minutę", HttpStatus.TOO_MANY_REQUESTS);
        }
        if (replyToId != null) {
            DiscussionMessage parent = messages.findById(replyToId)
                    .orElseThrow(() -> BusinessException.notFound("Wiadomość, na którą odpowiadasz, nie istnieje"));
            if (!parent.getComplaintId().equals(complaintId)) {
                throw new BusinessException("Można odpowiadać tylko w obrębie tej samej dyskusji", HttpStatus.BAD_REQUEST);
            }
        }

        DiscussionMessage message = new DiscussionMessage();
        message.setComplaintId(complaintId);
        message.setAuthorId(authorId);
        message.setType(MessageType.USER);
        message.setContent(content);
        message.setReplyToId(replyToId);
        DiscussionMessage saved = messages.save(message);

        MessageDto dto = toDto(saved, Map.of());
        broadcaster.broadcast(dto);
        return dto;
    }

    /** Wiadomość systemowa z rozgłoszeniem (WF-50, WF-44). */
    public void postSystemMessage(Long complaintId, String content) {
        DiscussionMessage message = new DiscussionMessage();
        message.setComplaintId(complaintId);
        message.setType(MessageType.SYSTEM);
        message.setContent(content);
        MessageDto dto = toDto(messages.save(message), Map.of());
        broadcaster.broadcast(dto);
    }

    /** Strona wiadomości od najnowszych, kursor = id ostatniej wiadomości (WF-45). */
    @Transactional(readOnly = true)
    public MessagesPage getPage(Long complaintId, Long before) {
        Pageable limit = PageRequest.of(0, PAGE_SIZE);
        List<DiscussionMessage> page = messages.findPage(complaintId, before, limit);
        Map<Long, UserDirectory.UserView> authors = loadAuthors(page);
        List<MessageDto> dtos = page.stream().map(m -> toDto(m, authors)).toList();
        Long nextCursor = page.size() == PAGE_SIZE ? page.get(page.size() - 1).getId() : null;
        return new MessagesPage(dtos, nextCursor);
    }

    /** Liczba widocznych wiadomości – jedyne, co widzi gość (WF-42). */
    @Transactional(readOnly = true)
    public long countVisible(Long complaintId) {
        return messages.countByComplaintIdAndHiddenFalseAndDeletedFalse(complaintId);
    }

    /** Edycja wiadomości w ciągu 15 minut przez autora (WF-46). */
    public MessageDto edit(Long messageId, Long userId, String content) {
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        if (!userId.equals(message.getAuthorId())) {
            throw new BusinessException("Tylko autor może edytować wiadomość", HttpStatus.FORBIDDEN);
        }
        if (message.getCreatedAt().isBefore(LocalDateTime.now().minusMinutes(EDIT_WINDOW_MINUTES))) {
            throw new BusinessException("Wiadomość można edytować tylko przez 15 minut od publikacji", HttpStatus.CONFLICT);
        }
        message.setContent(content);
        message.setEdited(true);
        MessageDto dto = toDto(messages.save(message), loadAuthors(List.of(message)));
        broadcaster.broadcast(dto);
        return dto;
    }

    /** Usunięcie logiczne wiadomości przez autora (WF-47). */
    public MessageDto delete(Long messageId, Long userId) {
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        if (!userId.equals(message.getAuthorId())) {
            throw new BusinessException("Tylko autor może usunąć wiadomość", HttpStatus.FORBIDDEN);
        }
        message.softDelete();
        MessageDto dto = toDto(messages.save(message), loadAuthors(List.of(message)));
        broadcaster.broadcast(dto);
        return dto;
    }

    /** Przypięcie jednej wiadomości przez organizatora aktywnej inicjatywy (WF-49). */
    public void pin(Long messageId, Long organizerId, boolean activeInitiative) {
        if (!activeInitiative) {
            throw new BusinessException("Przypinać wiadomości może wyłącznie organizator aktywnej inicjatywy",
                    HttpStatus.FORBIDDEN);
        }
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        messages.findByComplaintIdAndPinnedTrue(message.getComplaintId()).forEach(m -> m.setPinned(false));
        message.setPinned(true);
        messages.save(message);
        messages.saveAll(messages.findByComplaintIdAndPinnedTrue(message.getComplaintId()));
    }

    /** Odpięcie przypiętej wiadomości (organizator lub moderator). */
    public void unpin(Long messageId) {
        DiscussionMessage message = messages.findById(messageId)
                .orElseThrow(() -> BusinessException.notFound("Wiadomość nie istnieje"));
        if (!message.isPinned()) {
            return;
        }
        message.setPinned(false);
        messages.save(message);
    }

    @Transactional(readOnly = true)
    public Optional<DiscussionMessage> get(Long messageId) {
        return messages.findById(messageId);
    }

    private Map<Long, UserDirectory.UserView> loadAuthors(List<DiscussionMessage> page) {
        List<Long> ids = page.stream()
                .map(DiscussionMessage::getAuthorId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        return users.findByIds(ids);
    }

    private MessageDto toDto(DiscussionMessage m, Map<Long, UserDirectory.UserView> authors) {
        UserDirectory.UserView author = m.getAuthorId() == null ? null : authors.get(m.getAuthorId());
        boolean masked = m.isDeleted() || m.isHidden();
        return new MessageDto(
                m.getId(),
                m.getComplaintId(),
                m.getAuthorId(),
                author == null ? (m.getAuthorId() == null ? "System" : "Użytkownik usunięty") : users.displayName(author),
                null,
                m.getType(),
                masked ? null : m.getContent(),
                m.getReplyToId(),
                m.isEdited(),
                m.isDeleted(),
                m.isHidden(),
                m.isPinned(),
                m.getCreatedAt());
    }

    public record MessagesPage(List<MessageDto> messages, Long nextCursor) {}
}
