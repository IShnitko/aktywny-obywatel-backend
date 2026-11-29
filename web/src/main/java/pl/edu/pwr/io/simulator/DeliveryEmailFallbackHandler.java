package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.EmailSender;
import pl.edu.pwr.io.events.DeliveryEmailFallbackEvent;

/**
 * Konsument zdarzenia awaryjnego kanału e-mail (Faza 5): po wyczerpaniu prób REST
 * (Retry) / otwarciu CircuitBreaker / błędzie niepodlegającym ponowieniu pipeline
 * publikuje DeliveryEmailFallbackEvent, a ten handler faktycznie WYSYŁA treść
 * zgłoszenia kanałem e-mail (WF-26) przez EmailSender (SendGrid lub log w dev).
 *
 * Listener asynchroniczny (@ApplicationModuleListener) — wysyłka nie blokuje
 * pipeline'u dostarczeń; zdarzenie jest persystowane przez rejestr publikacji
 * Spring Modulith (dostarczenie co najmniej raz).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeliveryEmailFallbackHandler {

    private final EmailSender emailSender;

    @ApplicationModuleListener
    public void onDeliveryEmailFallback(DeliveryEmailFallbackEvent event) {
        if (event.email() == null || event.email().isBlank()
                || "(brak adresu)".equals(event.email())) {
            log.warn("Fallback e-mail dla zgłoszenia #{} → '{}': brak adresu e-mail instytucji — "
                    + "treść dostępna w rejestrze delivery/delivery_attempt (idempotencja {})",
                    event.complaintId(), event.institutionName(), event.institutionCode());
            return;
        }
        String subject = event.subject() != null
                ? event.subject()
                : "[Zgłoszenie #" + event.complaintId() + "] kanał awaryjny";
        boolean sent = emailSender.send(event.email(), subject, event.body());
        log.info("Fallback e-mail (zgłoszenie #{} → '{}'): {} — przyczyna REST: {}",
                event.complaintId(), event.institutionName(),
                sent ? "wysłano przez SendGrid" : "zarejestrowano w trybie logowania (dev)",
                event.reason());
    }
}
