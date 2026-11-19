package pl.edu.pwr.io.events;

/**
 * Publikowane po pozytywnej weryfikacji raportu z wspólnej akcji (WF-67).
 * Odbiorca: moduł zgłoszeń ustawia status RESOLVED ze źródłem COMMUNITY (WF-68).
 */
import java.util.List;

public record InitiativeCompletedEvent(
        Long complaintId,
        Long initiativeId,
        List<Long> participantUserIds
) {}
