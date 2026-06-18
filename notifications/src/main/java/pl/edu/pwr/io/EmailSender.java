package pl.edu.pwr.io;

import com.sendgrid.Method;
import com.sendgrid.Request;
import com.sendgrid.SendGrid;
import com.sendgrid.helpers.mail.Mail;
import com.sendgrid.helpers.mail.objects.Content;
import com.sendgrid.helpers.mail.objects.Email;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Wysyłka maili. Gdy skonfigurowano SendGrid (ustawiony sendgrid.api-key) - wysyła realnie,
 * w przeciwnym razie loguje treść (tryb deweloperski, działa bez konta SendGrid).
 */
@Component
@Slf4j
public class EmailSender {

    private final SendGrid sendGrid; // może być null
    private final String fromEmail;

    public EmailSender(
            @Autowired(required = false) SendGrid sendGrid,
            @Value("${sendgrid.from-email:noreply@aktywnyobywatel.pl}") String fromEmail) {
        this.sendGrid = sendGrid;
        this.fromEmail = fromEmail;
    }

    /** @return true jeśli wysłano przez SendGrid, false jeśli tylko zalogowano */
    public boolean send(String to, String subject, String body) {
        if (sendGrid == null) {
            log.info("[EMAIL - tryb logowania] do={}, temat='{}', tresc='{}'", to, subject, body);
            return false;
        }
        try {
            Mail mail = new Mail(new Email(fromEmail), subject, new Email(to),
                    new Content("text/plain", body));
            Request request = new Request();
            request.setMethod(Method.POST);
            request.setEndpoint("mail/send");
            request.setBody(mail.build());
            sendGrid.api(request);
            log.info("[EMAIL - wyslano] do={}, temat='{}'", to, subject);
            return true;
        } catch (IOException e) {
            log.error("Blad wysylki maila do {}: {}", to, e.getMessage());
            return false;
        }
    }
}
