package pl.edu.pwr.io.community;

import pl.edu.pwr.io.community.message.MessageType;

import java.time.LocalDateTime;

/**
 * DTO wiadomości dyskusji. Autor prezentowany jako „Imię N.” (WNF-32),
 * z oznaczeniem roli: organizator, autor zgłoszenia, moderator (WF-51).
 */
public record MessageDto(
        Long id,
        Long complaintId,
        Long authorId,
        String authorName,
        String authorRole,
        MessageType type,
        String content,
        Long replyToId,
        boolean edited,
        boolean deleted,
        boolean hidden,
        boolean pinned,
        LocalDateTime createdAt
) {}
