package pl.edu.pwr.io.events;

/**
 * Publikowane, gdy moderator odrzuca raport zakończenia inicjatywy (WF-69).
 * Odbiorca: moduł zgłoszeń przywraca status sprzed rozwiązania przez mieszkańców.
 */
public record InitiativeReportRejectedEvent(
        Long complaintId,
        Long initiativeId,
        String reason
) {}
