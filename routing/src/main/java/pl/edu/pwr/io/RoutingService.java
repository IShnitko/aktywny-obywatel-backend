package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class RoutingService {

    private final RouteDecisionRepository repository;
    private final ApplicationEventPublisher events;

    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        log.info("Routing complaint #{}", event.complaintId());

        String deptCode  = resolveCode(event.category());
        String deptEmail = resolveEmail(event.category());
        String deptName  = resolveName(event.category());

        RouteDecision decision = new RouteDecision();
        decision.setComplaintId(event.complaintId());
        decision.setDepartmentCode(deptCode);
        decision.setDepartmentEmail(deptEmail);
        decision.setDepartmentName(deptName);
        decision.setDecidedAt(LocalDateTime.now());
        repository.save(decision);

        ComplaintRoutedEvent event1 = new ComplaintRoutedEvent(
                event.complaintId(),
                deptEmail,
                deptName
        );
        events.publishEvent(event1);
        log.info("Published: " + event1);
    }

    private String resolveCode(String category) {
        return switch (category) {
            case "road"     -> "ROADS";
            case "lighting" -> "LIGHTS";
            case "garbage"  -> "WASTE";
            default         -> "GENERAL";
        };
    }

    private String resolveEmail(String category) {
        return switch (category) {
            case "road"     -> "drogi@gmina.pl";
            case "lighting" -> "oswietlenie@gmina.pl";
            case "garbage"  -> "odpady@gmina.pl";
            default         -> "urzad@gmina.pl";
        };
    }

    private String resolveName(String category) {
        return switch (category) {
            case "road"     -> "Dział Dróg";
            case "lighting" -> "Dział Oświetlenia";
            case "garbage"  -> "Gospodarka Odpadami";
            default         -> "Urząd Gminy";
        };
    }
}
