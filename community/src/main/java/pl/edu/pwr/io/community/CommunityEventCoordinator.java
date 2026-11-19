package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintStatusChangedEvent;
import pl.edu.pwr.io.events.InitiativeObjectionReceivedEvent;

import java.util.List;

/**
 * Odbiór zdarzeń innych modułów (rozdział 4 pracy): ComplaintCreatedEvent uruchamia
 * konsultację, ComplaintStatusChangedEvent aktualizuje dyskusję, anuluje konsultację
 * i aktywną inicjatywę po RESOLVED (WF-62), sprzeciw instytucji blokuje samoorganizację (WF-40).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CommunityEventCoordinator {

    private final ConsultationService consultationService;
    private final InitiativeService initiativeService;
    private final InitiativeRepository initiatives;
    private final DiscussionService discussionService;

    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        try {
            consultationService.startForComplaint(event);
        } catch (RuntimeException ex) {
            log.error("Nie udało się uruchomić konsultacji dla zgłoszenia #{}", event.complaintId(), ex);
        }
    }

    @ApplicationModuleListener
    public void onComplaintStatusChanged(ComplaintStatusChangedEvent event) {
        try {
            boolean resolved = "RESOLVED".equalsIgnoreCase(event.newStatus());
            if (resolved) {
                consultationService.cancelForComplaint(event.complaintId());
                cancelActiveInitiative(event.complaintId(),
                        "Zgłoszenie zostało rozwiązane przez instytucję – inicjatywa anulowana");
            } else {
                discussionService.postSystemMessage(event.complaintId(),
                        "Status zgłoszenia zmienił się na: " + event.newStatus() + ".");
            }
        } catch (RuntimeException ex) {
            log.error("Błąd przetwarzania zmiany statusu zgłoszenia #{}", event.complaintId(), ex);
        }
    }

    @ApplicationModuleListener
    public void onObjection(InitiativeObjectionReceivedEvent event) {
        try {
            consultationService.blockByObjection(event.complaintId(), event.reason());
            cancelActiveInitiative(event.complaintId(),
                    "Instytucja zgłosiła sprzeciw wobec samoorganizacji: "
                            + (event.reason() == null ? "" : event.reason()));
        } catch (RuntimeException ex) {
            log.error("Błąd obsługi sprzeciwu instytucji dla zgłoszenia #{}", event.complaintId(), ex);
        }
    }

    private void cancelActiveInitiative(Long complaintId, String reason) {
        initiatives.findFirstByComplaintIdAndStateIn(
                        complaintId, List.of(InitiativeState.PROPONOWANA, InitiativeState.ZBIERANIE_UCZESTNIKOW,
                                InitiativeState.POTWIERDZONA, InitiativeState.W_TRAKCIE,
                                InitiativeState.OCZEKUJE_NA_WERYFIKACJE))
                .ifPresent(active -> initiativeService.cancel(
                        active.getId(), null, reason, true));
    }
}
