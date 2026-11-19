package pl.edu.pwr.io.events;

import java.time.LocalDateTime;

/**
 * Publikowane po utworzeniu inicjatywy mieszkańców dla zgłoszenia.
 */
import java.util.List;

public record InitiativeCreatedEvent(
        Long complaintId,
        Long complaintAuthorId,
        Long initiativeId,
        String title,
        LocalDateTime startsAt,
        List<Long> participantUserIds
) {}
