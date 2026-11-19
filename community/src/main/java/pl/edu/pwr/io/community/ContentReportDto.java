package pl.edu.pwr.io.community;

import java.time.LocalDateTime;

/** Zgłoszenie nadużycia – reprezentacja API dla kolejki moderacji (WF-77).
 *  Wzbogacone o kontekst wiadomości (treść, autor, licznik zgłoszeń),
 *  aby panel moderatora pokazywał pełny obraz naruszenia bez dodatkowych zapytań. */
public record ContentReportDto(Long id, Long reporterId, String target,
                               Long messageId, Long initiativeId, String reason,
                               String status, LocalDateTime createdAt,
                               LocalDateTime decidedAt, Long decidedBy,
                               Long complaintId, String messageContent,
                               Long messageAuthorId, String messageAuthorName,
                               Boolean messageHidden, Boolean messageDeleted,
                               Long reportCount) {}
