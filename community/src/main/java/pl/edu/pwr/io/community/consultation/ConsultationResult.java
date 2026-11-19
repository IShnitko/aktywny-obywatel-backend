package pl.edu.pwr.io.community.consultation;

/**
 * Wynik kwalifikacji zgłoszenia (WF-37, WF-38, WF-41).
 */
public enum ConsultationResult {
    /** Głosowanie jeszcze trwa lub nie zostało rozstrzygnięte. */
    PENDING,
    /** Problem zakwalifikowano do samodzielnego rozwiązania przez mieszkańców. */
    APPROVED,
    /** Pozytywny wynik konsultacji, ale kategoria warunkowa – czeka na akceptację moderatora. */
    AWAITING_MODERATOR,
    /** Odrzucono: brak kworum lub za mało poparcia. */
    REJECTED,
    /** Anulowano bez wyniku (zgłoszenie rozwiązane, sprzeciw instytucji). */
    CANCELLED
}
