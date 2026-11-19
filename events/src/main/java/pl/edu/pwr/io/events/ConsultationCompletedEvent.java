package pl.edu.pwr.io.events;

/**
 * Publikowane po zamknięciu konsultacji mieszkańców dla zgłoszenia.
 * approved = wynik pozytywny (problem możliwy do rozwiązania przez mieszkańców).
 */
public record ConsultationCompletedEvent(
        Long complaintId,
        Long complaintAuthorId,
        boolean approved,
        boolean awaitingModerator,
        int votesPossible,
        int votesInstitution,
        int votesNoOpinion
) {}
