package pl.edu.pwr.io.events;

/**
 * Sprzeciw instytucji wobec samoorganizacji dla zgłoszenia (WF-40).
 * Publikowany przez warstwę integracji; moduł community anuluje aktywną inicjatywę
 * i blokuje tworzenie nowych dla tego zgłoszenia.
 */
public record InitiativeObjectionReceivedEvent(
        Long complaintId,
        String institutionName,
        String reason
) {}
