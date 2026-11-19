package pl.edu.pwr.io.events;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Publikowane po zmianie terminu lub miejsca inicjatywy (WF-60).
 * Odbiorca: moduł powiadomień informuje uczestników o konieczności ponownego potwierdzenia.
 */
public record InitiativeChangedEvent(
        Long complaintId,
        Long initiativeId,
        LocalDateTime newStartsAt,
        String newMeetingPlace,
        List<Long> participantUserIds
) {}
