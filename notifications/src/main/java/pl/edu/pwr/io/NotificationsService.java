package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;
import pl.edu.pwr.io.events.ComplaintStatusChangedEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationsService {

    private final EmailSender emailSender;

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Notifications: zgłoszenie #{} skierowane do {} ({})",
                event.complaintId(), event.departmentName(), event.departmentEmail());

        String subject = "Nowe zgłoszenie #" + event.complaintId();
        String body = String.format(
                "Do działu '%s' wpłynęło nowe zgłoszenie #%d. Prosimy o jego obsługę.",
                event.departmentName(), event.complaintId());

        emailSender.send(event.departmentEmail(), subject, body);
    }

    @ApplicationModuleListener
    public void onStatusChanged(ComplaintStatusChangedEvent event) {
        log.info("Notifications: status zgłoszenia #{} zmieniony na {} przez {}",
                event.complaintId(), event.newStatus(), event.departmentCode());

        String subject = "Aktualizacja zgłoszenia #" + event.complaintId();
        StringBuilder body = new StringBuilder(String.format(
                "Status zgłoszenia #%d został zmieniony na '%s'.",
                event.complaintId(), event.newStatus()));
        if (event.comment() != null && !event.comment().isBlank()) {
            body.append(" Komentarz: ").append(event.comment());
        }

        emailSender.send(event.departmentEmail(), subject, body.toString());
    }
}
