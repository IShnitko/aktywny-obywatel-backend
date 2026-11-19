package pl.edu.pwr.io.community;

/**
 * Poziom samoorganizacji kategorii zgłoszeń (WF-34, tabela 4.1 pracy).
 */
public enum SelfOrganizationLevel {
    /** Mieszkańcy mogą organizować akcje bez dodatkowych zgód. */
    ALLOWED,
    /** Wymagana dodatkowo akceptacja moderatora po pozytywnej konsultacji (WF-38). */
    CONDITIONAL,
    /** Samoorganizacja wykluczona ze względu na bezpieczeństwo lub kompetencje instytucji. */
    EXCLUDED,
    /** Poziom decyduje moderator dla konkretnego zgłoszenia (kategoria „Pozostałe zgłoszenia”). */
    MODERATOR_DECISION
}
