package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ComplaintStatusUpdater {

    private final ComplaintRepository repository;
    private final ComplaintHistoryRepository historyRepository;
    private final AuditService audit;

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Updating complaint status to ROUTED for complaint #{}", event.complaintId());

        repository.findById(event.complaintId()).ifPresentOrElse(
            complaint -> {
                ComplaintStatus oldStatus = complaint.getStatus();
                complaint.setStatus(ComplaintStatus.ROUTED);
                complaint.setAssignedDepartment(event.departmentName());
                repository.save(complaint);

                ComplaintHistory history = new ComplaintHistory();
                history.setComplaint(complaint);
                history.setOldStatus(oldStatus);
                history.setNewStatus(ComplaintStatus.ROUTED);
                history.setSource("SYSTEM");
                history.setComment("Zgłoszenie przekazano do urzędu: " + event.departmentName());
                historyRepository.save(history);

                // Faza 4 (audyt): automatyczne przekierowanie zgłoszenia przez silnik routingu.
                audit.record(AuditAction.COMPLAINT_STATUS_CHANGED, null, "SYSTEM", "COMPLAINT",
                        complaint.getId(), Map.of(
                                "oldStatus", String.valueOf(oldStatus),
                                "newStatus", "ROUTED",
                                "department", String.valueOf(event.departmentName())),
                        null);

                log.info("Complaint #{} status updated to ROUTED and history saved", event.complaintId());
            },
            () -> log.warn("Complaint #{} not found for status update", event.complaintId())
        );
    }
}

