package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.beans.factory.annotation.Value;
import pl.edu.pwr.io.events.PasswordResetRequestedEvent;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ComplaintRouteCancelledEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;
import pl.edu.pwr.io.events.ComplaintStatusChangedEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationsService {

    private final EmailSender emailSender;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    @ApplicationModuleListener
    public void onPasswordResetRequested(PasswordResetRequestedEvent event) {
        String link = frontendUrl + "/reset-hasla?token=" + event.token();
        String body = "Otrzymaliśmy prośbę o zresetowanie hasła do konta w serwisie Aktywny Obywatel. "
                + "Aby ustawić nowe hasło, kliknij w link (ważny 60 minut): " + link
                + " Jeśli to nie Ty wysłałeś(-aś) prośbę, zignoruj tę wiadomość.";
        emailSender.send(event.email(), "Reset hasła - Aktywny Obywatel", body);
    }

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Notifications: zgłoszenie #{} skierowane do {} ({})",
                event.complaintId(), event.departmentName(), event.departmentEmail());

        if (event.pushSucceeded()) {
            log.info("Skipping email fallback after successful integration delivery for complaint #{}",
                    event.complaintId());
            return;
        }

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

    @ApplicationModuleListener
    public void onRouteCancelled(ComplaintRouteCancelledEvent event) {
        log.info("Notifications: anulowanie przekazania zgłoszenia #{} z {}",
                event.complaintId(), event.oldDepartmentName());

        if (event.oldDepartmentEmail() != null && !event.oldDepartmentEmail().isBlank()) {
            String subject = "Anulowanie przekazania zgłoszenia #" + event.complaintId();
            String body = String.format(
                    "Informujemy, że zgłoszenie #%d zostało ręcznie przeniesione do innego wydziału " +
                    "lub cofnięte. Prosimy o zaprzestanie jego obsługi w dziale '%s'.",
                    event.complaintId(), event.oldDepartmentName());

            emailSender.send(event.oldDepartmentEmail(), subject, body);
        }
    }
}
