package pl.edu.pwr.io.community.initiative;

/**
 * Stany inicjatywy – maszyna stanów z tabeli 4.2 pracy (WF-52…WF-69).
 */
public enum InitiativeState {
    /** Oczekuje na akceptację moderatora (kategorie warunkowe). */
    PROPONOWANA,
    /** Trwa zbieranie deklaracji udziału. */
    ZBIERANIE_UCZESTNIKOW,
    /** Osiągnięto minimum uczestników (WF-58). */
    POTWIERDZONA,
    /** Działanie prowadzone (WF-65). */
    W_TRAKCIE,
    /** Raport dodany, trwa weryfikacja (WF-66, WF-67). */
    OCZEKUJE_NA_WERYFIKACJE,
    /** Raport potwierdzony – stan końcowy. */
    ZAKONCZONA,
    /** Inicjatywa anulowana (organizator, moderator, system, sprzeciw) – stan końcowy. */
    ANULOWANA,
    /** Inicjatywę odrzucił moderator (kategorie warunkowe) – stan końcowy. */
    ODRZUCONA;

    public boolean isActive() {
        return this == PROPONOWANA || this == ZBIERANIE_UCZESTNIKOW
                || this == POTWIERDZONA || this == W_TRAKCIE || this == OCZEKUJE_NA_WERYFIKACJE;
    }

    public boolean isTerminal() {
        return !isActive();
    }
}
