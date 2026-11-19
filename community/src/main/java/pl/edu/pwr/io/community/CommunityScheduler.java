package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.events.InitiativeReminderEvent;

import java.util.List;

/**
 * Zadania okresowe modułu (rozdział 4 pracy): zamykanie konsultacji (WF-37),
 * przypomnienia 24 h przed akcją (WF-70), automatyczne anulowanie przy braku
 * uczestników (WF-62, S6). Każda operacja jest idempotentna (WNF-25): zamknięcie
 * zmienia stan konsultacji, przypomnienie ma znacznik w bazie, anulowanie działa
 * tylko na inicjatywach w stanach zbierania.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CommunityScheduler {

    private final ConsultationService consultationService;
    private final InitiativeService initiativeService;
    private final ApplicationEventPublisher events;

    @Scheduled(fixedDelayString = "PT1M")
    public void closeExpiredConsultations() {
        try {
            consultationService.closeExpired();
        } catch (RuntimeException ex) {
            log.error("Zamykanie konsultacji nie powiodło się", ex);
        }
    }

    @Scheduled(fixedDelayString = "PT5M")
    public void sendReminders() {
        try {
            List<Initiative> toRemind = initiativeService.findInitiativesForReminder();
            for (Initiative initiative : toRemind) {
                events.publishEvent(new InitiativeReminderEvent(
                        initiative.getComplaintId(), initiative.getId(),
                        initiativeService.goingParticipants(initiative.getId())));
                initiativeService.markReminderSent(initiative);
            }
        } catch (RuntimeException ex) {
            log.error("Wysyłanie przypomnień nie powiodło się", ex);
        }
    }

    @Scheduled(fixedDelayString = "PT10M")
    public void autoCancelUnderstaffed() {
        try {
            initiativeService.autoCancelOverdue();
        } catch (RuntimeException ex) {
            log.error("Automatyczne anulowanie inicjatyw nie powiodło się", ex);
        }
    }
}
