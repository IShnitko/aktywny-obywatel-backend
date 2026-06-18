package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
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
    private final ApplicationEventPublisher events;

    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        log.info("Routing complaint #{} (kategoria: {})", event.complaintId(), event.category());

        String deptName  = "Urząd Gminy";   // fallback
        String deptEmail = null;
        String deptApiUrl = null;

        // 1. Reguła routingu dla kategorii -> nazwa wydziału
        var rule = ruleRepository.findByCategory(event.category()).orElse(null);
        if (rule != null && rule.getDepartmentName() != null && !rule.getDepartmentName().isBlank()) {
            deptName = rule.getDepartmentName();
            // 2. Dane wydziału (email, apiUrl) z konfiguracji wydziałów
            var dept = departmentRepository.findByName(deptName).orElse(null);
            if (dept != null) {
                deptEmail = dept.getEmail();
                deptApiUrl = dept.getApiUrl();
            }
        } else {
            log.warn("Brak reguły routingu dla kategorii '{}' - kieruję do domyślnego urzędu", event.category());
        }

        String deptCode = deptName;

        RouteDecision decision = new RouteDecision();
        decision.setComplaintId(event.complaintId());
        decision.setDepartmentCode(deptCode);
        decision.setDepartmentEmail(deptEmail);
        decision.setDepartmentName(deptName);
        decision.setDecidedAt(LocalDateTime.now());
        repository.save(decision);

        if (deptApiUrl != null && !deptApiUrl.isBlank()) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("complaintId", event.complaintId());
            payload.put("category", event.category());
            payload.put("address", event.address());
            payload.put("department", deptName);
            pushClient.push(deptApiUrl, payload);
        }

        ComplaintRoutedEvent routed = new ComplaintRoutedEvent(
                event.complaintId(),
                deptName,
                deptEmail,
                deptCode
        );
        events.publishEvent(routed);
        log.info("Published: {}", routed);
    }

    @Transactional(readOnly = true)
    public List<Long> getComplaintIdsForDepartment(String departmentCode) {
        return repository.findByDepartmentCode(departmentCode)
                .stream()
                .map(RouteDecision::getComplaintId)
                .toList();
    }

    @Transactional(readOnly = true)
    public RouteDecision getDecisionForComplaint(Long complaintId) {
        return repository.findByComplaintId(complaintId).orElse(null);
    }

    @Transactional(readOnly = true)
    public boolean belongsToDepartment(Long complaintId, String departmentCode) {
        return repository.findByComplaintId(complaintId)
                .map(d -> d.getDepartmentCode() != null
                        && d.getDepartmentCode().equalsIgnoreCase(departmentCode))
                .orElse(false);
    }
}
