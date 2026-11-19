package pl.edu.pwr.io.events;

/**
 * Publikowane po anulowaniu inicjatywy (organizator, moderator, system lub sprzeciw instytucji).
 */
import java.util.List;

public record InitiativeCancelledEvent(
        Long complaintId,
        Long initiativeId,
        String reason,
        List<Long> participantUserIds
) {}
