package pl.edu.pwr.io.community.consultation;

/**
 * Stan konsultacji mieszkańców dla zgłoszenia.
 */
public enum ConsultationStatus {
    /** Konsultacja trwa, głosy są przyjmowane. */
    OPEN,
    /** Kategoria wymaga decyzji moderatora o poziomie – konsultacja jeszcze nie ruszyła (WF-38). */
    WAITING_POLICY,
    /** Konsultacja zamknięta, wynik wyznaczony. */
    CLOSED,
    /** Konsultacja anulowana (np. zgłoszenie rozwiązane przez instytucję). */
    CANCELLED
}
