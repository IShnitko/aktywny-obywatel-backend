package pl.edu.pwr.io.events;

/**
 * Publikowane po osiągnięciu minimalnej liczby deklaracji udziału (WF-58).
 */
import java.util.List;

public record InitiativeConfirmedEvent(
        Long complaintId,
        Long initiativeId,
        int participantCount,
        List<Long> participantUserIds
) {}
