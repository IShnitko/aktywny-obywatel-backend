package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationsService {

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Notifications: Sending notification for complaint #{} to department: {} ({})",
                event.complaintId(), event.departmentName(), event.departmentEmail());
        
        try {
            sendEmail(event.departmentEmail(), event.departmentName(), event.complaintId());
            log.info("Notifications: Email sent successfully to {}", event.departmentEmail());
        } catch (Exception e) {
            log.error("Notifications: Failed to send email to {}: {}", event.departmentEmail(), e.getMessage());
        }
    }

    private void sendEmail(String email, String departmentName, Long complaintId) {
        // TODO: Implement actual email sending via SendGrid
        // This is a placeholder implementation
        log.info("Notifications: Would send email to {} about complaint #{}", email, complaintId);
        
        // Example using SendGrid (when configured):
        // String subject = "New complaint #" + complaintId + " routed to your department";
        // String content = "A new complaint has been routed to " + departmentName + 
        //                  "\nComplaint ID: " + complaintId +
        //                  "\nPlease review and take appropriate action.";
        // Send via SendGrid
    }
}

