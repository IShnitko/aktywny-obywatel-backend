package pl.edu.pwr.io.events;

/**
 * Publikowane przez zadanie okresowe ok. 24 h przed terminem inicjatywy (WF-70).
 * Odbiorca: moduł powiadomień wysyła e-mail do uczestników.
 */
import java.util.List;

public record InitiativeReminderEvent(
        Long complaintId,
        Long initiativeId,
        List<Long> participantUserIds
) {}
