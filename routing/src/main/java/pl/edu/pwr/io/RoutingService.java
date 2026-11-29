package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintManualRouteRequestedEvent;
import pl.edu.pwr.io.events.ComplaintRouteCancelledEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class RoutingService {

    private final RouteDecisionRepository repository;
    private final RoutingRuleRepository ruleRepository;
    private final DepartmentRepository departmentRepository;
    private final DepartmentPushClient pushClient;
    private final DepartmentIntegrationDispatcher integrationDispatcher;
    private final ApplicationEventPublisher events;

    /**
     * Reaguje na utworzenie zgłoszenia: na podstawie skonfigurowanej reguły routingu
     * znajduje wydział, zapisuje decyzję i publikuje zdarzenie o skierowaniu.
     * Gdy brak reguły/wydziału - używa wartości domyślnych (fallback).
     */
    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        log.info("Routing complaint #{} (kategoria: {})", event.complaintId(), event.category());

        String deptName  = "Urząd Gminy";   // fallback
        String deptEmail = null;
        String deptApiUrl = null;
        Department department = null;

        // 1. Reguła routingu dla kategorii -> nazwa wydziału
        var rule = ruleRepository.findByCategory(event.category()).orElse(null);
        if (rule != null && rule.getDepartmentName() != null && !rule.getDepartmentName().isBlank()) {
            deptName = rule.getDepartmentName();
            // 2. Dane wydziału (email, apiUrl) z konfiguracji wydziałów
            department = departmentRepository.findByName(deptName).orElse(null);
            if (department != null) {
                deptEmail = department.getEmail();
                deptApiUrl = department.getApiUrl();
            }
        } else {
            log.warn("Brak reguły routingu dla kategorii '{}' - kieruję do domyślnego urzędu", event.category());
        }

        // departmentCode = nazwa wydziału (nazwa jest unikalna)
        String deptCode = deptName;

        RouteDecision decision = new RouteDecision();
        decision.setComplaintId(event.complaintId());
        decision.setDepartmentCode(deptCode);
        decision.setDepartmentEmail(deptEmail);
        decision.setDepartmentName(deptName);
        decision.setDecidedAt(LocalDateTime.now());
        repository.save(decision);

        // PUSH: jeśli wydział ma skonfigurowany apiUrl, wysyłamy zgłoszenie do jego systemu
        boolean pushSucceeded = false;
        if (department != null && deptApiUrl != null && !deptApiUrl.isBlank()) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("complaintId", event.complaintId());
            payload.put("category", event.category());
            payload.put("address", event.address());
            payload.put("department", deptName);
            payload.put("urgent", event.urgent());
            pushSucceeded = integrationDispatcher.push(department, payload);
        }

        // Kolejność pól rekordu: (complaintId, departmentName, departmentEmail, departmentCode)
        ComplaintRoutedEvent routed = new ComplaintRoutedEvent(
                event.complaintId(),
                deptName,
                deptEmail,
                deptCode,
                pushSucceeded
        );
        events.publishEvent(routed);
        log.info("Published: {}", routed);
    }

    @ApplicationModuleListener
    public void onManualRouteRequested(ComplaintManualRouteRequestedEvent event) {
        log.info("Manual routing complaint #{} to department {}", event.complaintId(), event.departmentName());

        if (event.oldDepartmentName() != null) {
            var oldDept = departmentRepository.findByName(event.oldDepartmentName()).orElse(null);
            if (oldDept != null) {
                if (oldDept.getApiUrl() != null && !oldDept.getApiUrl().isBlank()) {
                    java.util.Map<String, Object> cancelPayload = new java.util.HashMap<>();
                    cancelPayload.put("action", "CANCEL");
                    cancelPayload.put("complaintId", event.complaintId());
                    pushClient.push(oldDept.getApiUrl(), cancelPayload);
                    log.info("Sent CANCEL webhook to old department: {}", event.oldDepartmentName());
                }
                ComplaintRouteCancelledEvent cancelledEvent = new ComplaintRouteCancelledEvent(
                        event.complaintId(),
                        event.oldDepartmentName(),
                        oldDept.getEmail()
                );
                events.publishEvent(cancelledEvent);
            }
        }

        if (event.departmentName() == null) {
            // Re-routing to 'Brak' (None)
            repository.findByComplaintId(event.complaintId()).ifPresent(repository::delete);
            return;
        }

        String deptEmail = null;
        String deptApiUrl = null;
        Department department = departmentRepository.findByName(event.departmentName()).orElse(null);
        if (department != null) {
            deptEmail = department.getEmail();
            deptApiUrl = department.getApiUrl();
        }

        RouteDecision decision = repository.findByComplaintId(event.complaintId()).orElse(new RouteDecision());
        decision.setComplaintId(event.complaintId());
        decision.setDepartmentCode(event.departmentName());
        decision.setDepartmentEmail(deptEmail);
        decision.setDepartmentName(event.departmentName());
        decision.setDecidedAt(LocalDateTime.now());
        repository.save(decision);

        boolean pushSucceeded = false;
        if (department != null && deptApiUrl != null && !deptApiUrl.isBlank()) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("complaintId", event.complaintId());
            payload.put("category", event.category());
            payload.put("address", event.addressDisplayName());
            payload.put("department", event.departmentName());
            payload.put("urgent", event.urgent());
            pushSucceeded = integrationDispatcher.push(department, payload);
        }

        ComplaintRoutedEvent routed = new ComplaintRoutedEvent(
                event.complaintId(),
                event.departmentName(),
                deptEmail,
                event.departmentName(),
                pushSucceeded
        );
        events.publishEvent(routed);
        log.info("Published manual routing event: {}", routed);
    }

    /** Lista ID zgłoszeń skierowanych do danego urzędu (po nazwie/kodzie wydziału). */
    @Transactional(readOnly = true)
    public List<Long> getComplaintIdsForDepartment(String departmentCode) {
        return repository.findByDepartmentCode(departmentCode)
                .stream()
                .map(RouteDecision::getComplaintId)
                .toList();
    }

    /** Decyzja routingu dla danego zgłoszenia (np. żeby poznać urząd). */
    @Transactional(readOnly = true)
    public RouteDecision getDecisionForComplaint(Long complaintId) {
        return repository.findByComplaintId(complaintId).orElse(null);
    }

    /** Czy dane zgłoszenie należy do urzędu o podanym kodzie. */
    @Transactional(readOnly = true)
    public boolean belongsToDepartment(Long complaintId, String departmentCode) {
        return repository.findByComplaintId(complaintId)
                .map(d -> d.getDepartmentCode() != null
                        && d.getDepartmentCode().equalsIgnoreCase(departmentCode))
                .orElse(false);
    }
}
