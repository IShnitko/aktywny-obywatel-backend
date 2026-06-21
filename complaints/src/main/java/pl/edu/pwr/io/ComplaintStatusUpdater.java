package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ComplaintStatusUpdater {

    private final ComplaintRepository repository;
    private final ComplaintHistoryRepository historyRepository;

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
                
                log.info("Complaint #{} status updated to ROUTED and history saved", event.complaintId());
            },
            () -> log.warn("Complaint #{} not found for status update", event.complaintId())
        );
    }
}

