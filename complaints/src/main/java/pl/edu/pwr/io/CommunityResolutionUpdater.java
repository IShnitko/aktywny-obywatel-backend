package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.events.InitiativeCompletedEvent;
import pl.edu.pwr.io.events.InitiativeReportRejectedEvent;

/**
 * Rozszerzenie modułu zgłoszeń o nowe źródła zmian statusu (rozdział 1.4 pracy):
 * rozwiązanie problemu przez mieszkańców (WF-68) oraz powrót do statusu
 * poprzedniego po odrzuceniu raportu przez moderatora (WF-69).
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class CommunityResolutionUpdater {

    private final ComplaintRepository repository;
    private final ComplaintHistoryRepository historyRepository;

    /** Potwierdzona wspólna akcja: status RESOLVED ze źródłem COMMUNITY (WF-68). */
    @ApplicationModuleListener
    public void onInitiativeCompleted(InitiativeCompletedEvent event) {
        repository.findById(event.complaintId()).ifPresentOrElse(complaint -> {
            ComplaintStatus oldStatus = complaint.getStatus();
            complaint.setStatus(ComplaintStatus.RESOLVED);
            repository.save(complaint);

            ComplaintHistory history = new ComplaintHistory();
            history.setComplaint(complaint);
            history.setOldStatus(oldStatus);
            history.setNewStatus(ComplaintStatus.RESOLVED);
            history.setSource("COMMUNITY");
            history.setComment("Problem rozwiązany przez mieszkańców (inicjatywa #" + event.initiativeId() + ")");
            historyRepository.save(history);
            log.info("Complaint #{} resolved by community (initiative #{}{})", event.complaintId(),
                    event.initiativeId(), oldStatus != null ? ", previous status " + oldStatus : "");
        }, () -> log.warn("Complaint #{} not found for community resolution", event.complaintId()));
    }

    /** Odrzucenie raportu: powrót do statusu sprzed rozwiązania przez mieszkańców (WF-69). */
    @ApplicationModuleListener
    public void onInitiativeReportRejected(InitiativeReportRejectedEvent event) {
        repository.findById(event.complaintId()).ifPresentOrElse(complaint -> {
            if (complaint.getStatus() != ComplaintStatus.RESOLVED) {
                return;
            }
            ComplaintStatus previous = historyRepository
                    .findTopByComplaintIdAndNewStatusOrderByCreatedAtDesc(
                            event.complaintId(), ComplaintStatus.RESOLVED)
                    .map(ComplaintHistory::getOldStatus)
                    .orElse(ComplaintStatus.IN_PROGRESS);
            if (previous == null || previous == ComplaintStatus.RESOLVED) {
                previous = ComplaintStatus.IN_PROGRESS;
            }
            complaint.setStatus(previous);
            repository.save(complaint);

            ComplaintHistory history = new ComplaintHistory();
            history.setComplaint(complaint);
            history.setOldStatus(ComplaintStatus.RESOLVED);
            history.setNewStatus(previous);
            history.setSource("MODERATOR");
            history.setComment("Raport wspólnej akcji odrzucony: "
                    + (event.reason() == null ? "" : event.reason()));
            historyRepository.save(history);
            log.info("Complaint #{} restored to {} after report rejection", event.complaintId(), previous);
        }, () -> log.warn("Complaint #{} not found for report rejection", event.complaintId()));
    }
}
