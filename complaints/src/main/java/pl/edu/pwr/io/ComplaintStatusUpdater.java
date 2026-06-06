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

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Updating complaint status to ROUTED for complaint #{}", event.complaintId());
        
        repository.findById(event.complaintId()).ifPresentOrElse(
            complaint -> {
                complaint.setStatus(ComplaintStatus.ROUTED);
                repository.save(complaint);
                log.info("Complaint #{} status updated to ROUTED", event.complaintId());
            },
            () -> log.warn("Complaint #{} not found for status update", event.complaintId())
        );
    }
}

