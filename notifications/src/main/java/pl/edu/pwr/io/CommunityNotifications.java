package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ConsultationCompletedEvent;
import pl.edu.pwr.io.events.InitiativeCancelledEvent;
import pl.edu.pwr.io.events.InitiativeChangedEvent;
import pl.edu.pwr.io.events.InitiativeCompletedEvent;
import pl.edu.pwr.io.events.InitiativeConfirmedEvent;
import pl.edu.pwr.io.events.InitiativeCreatedEvent;
import pl.edu.pwr.io.events.InitiativeReminderEvent;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import java.util.List;

/**
 * Powiadomienia e-mail modułu community (WF-70): wynik konsultacji, nowa inicjatywa,
 * potwierdzenie, zmiana terminu, anulowanie, zakończenie oraz przypomnienie 24 h
 * przed terminem. Lista odbiorców przekazywana w zdarzeniach – moduł powiadomień
 * nie zna wewnętrznych struktur modułu community.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CommunityNotifications {

    private final EmailSender emailSender;
    private final UserRepository users;

    @ApplicationModuleListener
    public void onConsultationCompleted(ConsultationCompletedEvent event) {
        if (event.complaintAuthorId() == null) {
            return;
        }
        String verdict = event.approved()
                ? "Mieszkańcy uznali, że problem można rozwiązać samodzielnie."
                : "Konsultacja zakończyła się bez poparcia dla samoorganizacji.";
        sendToUser(event.complaintAuthorId(),
                "Wynik konsultacji dla zgłoszenia #" + event.complaintId(),
                verdict + " Szczegóły znajdziesz na stronie zgłoszenia.");
    }

    @ApplicationModuleListener
    public void onInitiativeCreated(InitiativeCreatedEvent event) {
        sendToUsers(event.participantUserIds(), List.of(event.complaintAuthorId()),
                "Nowa inicjatywa dla zgłoszenia #" + event.complaintId(),
                "Utworzono inicjatywę '" + event.title() + "'. Zapoznaj się z nią i zadeklaruj udział.");
    }

    @ApplicationModuleListener
    public void onInitiativeConfirmed(InitiativeConfirmedEvent event) {
        sendToUsers(event.participantUserIds(), List.of(),
                "Inicjatywa potwierdzona (zgłoszenie #" + event.complaintId() + ")",
                "Zebrano minimalną liczbę uczestników (" + event.participantCount() + ") – akcja odbędzie się.");
    }

    @ApplicationModuleListener
    public void onInitiativeChanged(InitiativeChangedEvent event) {
        sendToUsers(event.participantUserIds(), List.of(),
                "Zmiana inicjatywy – potwierdź udział (zgłoszenie #" + event.complaintId() + ")",
                "Termin lub miejsce wspólnej akcji się zmieniło. Zadeklaruj ponownie, czy bierzesz udział.");
    }

    @ApplicationModuleListener
    public void onInitiativeCancelled(InitiativeCancelledEvent event) {
        sendToUsers(event.participantUserIds(), List.of(),
                "Inicjatywa anulowana (zgłoszenie #" + event.complaintId() + ")",
                event.reason() == null ? "Inicjatywa została anulowana." : event.reason());
    }

    @ApplicationModuleListener
    public void onInitiativeCompleted(InitiativeCompletedEvent event) {
        sendToUsers(event.participantUserIds(), List.of(),
                "Dziękujemy za wspólną akcję (zgłoszenie #" + event.complaintId() + ")",
                "Inicjatywa została zakończona, a problem oznaczono jako rozwiązany przez mieszkańców.");
    }

    @ApplicationModuleListener
    public void onInitiativeReminder(InitiativeReminderEvent event) {
        sendToUsers(event.participantUserIds(), List.of(),
                "Przypomnienie o inicjatywie (zgłoszenie #" + event.complaintId() + ")",
                "Wspólna akcja odbędzie się w ciągu najbliższych 24 godzin. Sprawdź szczegóły.");
    }

    private void sendToUsers(List<Long> userIds, List<Long> extra, String subject, String body) {
        List<Long> all = new java.util.ArrayList<>(userIds == null ? List.of() : userIds);
        if (extra != null) {
            extra.forEach(id -> {
                if (id != null && !all.contains(id)) {
                    all.add(id);
                }
            });
        }
        for (Long userId : all) {
            sendToUser(userId, subject, body);
        }
    }

    private void sendToUser(Long userId, String subject, String body) {
        if (userId == null) {
            return;
        }
        users.findById(userId).map(User::getEmail).ifPresentOrElse(
                email -> emailSender.send(email, subject, body),
                () -> log.warn("Nie znaleziono użytkownika #{} dla powiadomienia '{}'", userId, subject));
    }
}
