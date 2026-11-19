package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.InstitutionChannels;
import pl.edu.pwr.io.RouteDecision;
import pl.edu.pwr.io.RoutingService;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Obsługa komunikatów przychodzących od systemów zewnętrznych instytucji
 * (webhook we własnym formacie urzędu, WF-88, scenariusz S7).
 * Przepływ: kod zewnętrzny → mapowanie słownika → walidacja przejścia →
 * zmiana statusu w portalu (z oficjalną odpowiedzią i powiadomieniem
 * mieszkańca) → wpis w dzienniku inbound_message_log.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InboundWebhookService {

    private final ExternalCaseRepository caseRepository;
    private final InboundMessageLogRepository logRepository;
    private final StatusMappingService statusMapping;
    private final ComplaintsService complaintsService;
    private final RoutingService routingService;

    /** Żądanie webhooka — format WŁASNY systemu zewnętrznego (nie kanoniczny). */
    public record ExternalStatusUpdate(
            String externalCaseId,
            Long complaintId,
            String externalStatus,
            String officialResponse,
            String operatorName) {}

    public record WebhookResult(
            boolean accepted,
            String mappedStatus,
            String reason,
            Long complaintId,
            String externalStatus,
            Long logId) {}

    /**
     * Przetworzenie webhooka instytucji. Zawsze zapisuje wpis w dzienniku.
     * Identyfikator instytucji przyjmuje KOD (ZDIUM, ZZM, ...) lub pełną nazwę
     * wydziału (kanał REST PULL) — obie formy są normalizowane do kodu (S7).
     */
    @Transactional
    public WebhookResult process(String institutionCode, ExternalStatusUpdate update, String source) {
        var specOpt = InstitutionChannels.byFullName(institutionCode);
        String code = specOpt.map(InstitutionChannels.Spec::code)
                .orElseGet(() -> institutionCode == null ? "" : institutionCode.trim().toUpperCase());

        // 1. Odszukanie sprawy w zewnętrznym systemie instytucji
        ExternalCase externalCase = findCase(code, update);
        if (externalCase == null) {
            return logAndReject(code, update, "NO_SUCH_CASE",
                    "Nie znaleziono sprawy w skrzynce instytucji", source, null);
        }

        // 2. Mapowanie zewnętrznego słownika statusów (WF-85)
        String mapped = statusMapping.map(code, update.externalStatus());
        if (mapped == null) {
            return logAndReject(code, update, "UNKNOWN_EXTERNAL_STATUS",
                    "Nieznany status zewnętrzny '" + update.externalStatus()
                            + "' — brak w słowniku instytucji " + code, source, externalCase);
        }

        // 3. Walidacja przejścia (odrzucamy cofnięcie w tył, np. IN_PROGRESS → NEW)
        if (!statusMapping.isTransitionAllowed(externalCase.getCanonicalStatus(), mapped)) {
            return logAndReject(code, update, "INVALID_TRANSITION",
                    "Niedozwolone cofnięcie statusu: " + externalCase.getCanonicalStatus()
                            + " → " + mapped, source, externalCase);
        }

        // 4. Zastosowanie statusu kanonicznego w portalu (z powiadomieniem mieszkańca)
        String institutionName = externalCase.getInstitutionCode();
        InstitutionChannels.Spec spec = InstitutionChannels.byCode(code).orElse(null);
        String departmentName = spec != null ? spec.fullName() : institutionName;
        RouteDecision decision = routingService.getDecisionForComplaint(externalCase.getComplaintId());
        String departmentEmail = decision != null ? decision.getDepartmentEmail() : null;
        String comment = buildComment(code, update, spec);

        ComplaintResponseDto updated = complaintsService.changeStatusByDepartment(
                externalCase.getComplaintId(),
                pl.edu.pwr.io.ComplaintStatus.valueOf(mapped),
                departmentName,
                departmentEmail,
                comment);

        // 5. Aktualizacja sprawy zewnętrznej + dziennik
        externalCase.setExternalStatus(update.externalStatus());
        externalCase.setCanonicalStatus(mapped);
        externalCase.setOfficialResponse(comment);
        externalCase.setUpdatedAt(LocalDateTime.now());
        caseRepository.save(externalCase);

        InboundMessageLog entry = new InboundMessageLog();
        entry.setInstitutionCode(code);
        entry.setComplaintId(externalCase.getComplaintId());
        entry.setExternalStatus(update.externalStatus());
        entry.setMappedStatus(mapped);
        entry.setAccepted(true);
        entry.setReason("OK");
        entry.setPayload(jsonOf(update));
        entry.setSource(source);
        entry.setReceivedAt(LocalDateTime.now());
        logRepository.save(entry);

        log.info("Webhook {}: sprawa #{} (zgłoszenie #{}): {} → {}",
                code, externalCase.getId(), externalCase.getComplaintId(), update.externalStatus(), mapped);

        return new WebhookResult(true, mapped, "OK", externalCase.getComplaintId(),
                update.externalStatus(), entry.getId());
    }

    private ExternalCase findCase(String code, ExternalStatusUpdate update) {
        if (update.externalCaseId() != null && !update.externalCaseId().isBlank()) {
            try {
                Long caseId = Long.valueOf(update.externalCaseId().trim());
                var byId = caseRepository.findById(caseId);
                if (byId.isPresent() && byId.get().getInstitutionCode().equalsIgnoreCase(code)) {
                    return byId.get();
                }
            } catch (NumberFormatException ignored) {
                // identyfikator zewnętrzny nie jest numerycznym ID — szukamy po complaintId
            }
        }
        if (update.complaintId() != null) {
            var existing = caseRepository.findByInstitutionCodeAndComplaintId(code, update.complaintId());
            if (existing.isPresent()) return existing.get();
            // Instytucja PULL (np. ZDiUM) rejestruje sprawę w swoim systemie przy pierwszym
            // kontakcie — zgłoszenie pobrała wcześniej kanałem GET /api/integration/complaints.
            return registerPullCase(code, update.complaintId());
        }
        return null;
    }

    /** Rejestracja sprawy w zewnętrznym systemie instytucji PULL przy pierwszym statusie. */
    private ExternalCase registerPullCase(String code, Long complaintId) {
        ComplaintResponseDto complaint = complaintsService.getById(complaintId);
        String idempotencyKey = InstitutionChannels.idempotencyKey(complaintId, code.toLowerCase());
        ExternalCase created = new ExternalCase();
        created.setInstitutionCode(code.length() > 32 ? code.substring(0, 32) : code);
        created.setComplaintId(complaintId);
        created.setIdempotencyKey(idempotencyKey);
        created.setTitle(complaint.title());
        created.setDescription(complaint.description());
        created.setCategory(complaint.category());
        created.setAddress(complaint.address() != null ? complaint.address().displayName() : null);
        created.setUrgent(Boolean.TRUE.equals(complaint.urgent()));
        created.setPayload(canonicalOf(complaint, idempotencyKey, code));
        created.setCanonicalStatus(complaint.status() != null ? complaint.status().name() : "ROUTED");
        created.setReceivedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        return caseRepository.save(created);
    }

    private String canonicalOf(ComplaintResponseDto c, String idempotencyKey, String code) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"complaintId\":").append(c.id());
        sb.append(",\"idempotencyKey\":\"").append(idempotencyKey).append('"');
        sb.append(",\"title\":\"").append(c.title() == null ? "" : c.title().replace("\"", "'")).append('"');
        sb.append(",\"category\":\"").append(c.category()).append('"');
        sb.append(",\"address\":\"").append(c.address() == null ? "" : c.address().displayName().replace("\"", "'")).append('"');
        sb.append(",\"urgent\":").append(Boolean.TRUE.equals(c.urgent()));
        sb.append(",\"institutionCode\":\"").append(code).append('"');
        sb.append(",\"source\":\"REST_PULL\"");
        sb.append('}');
        return sb.toString();
    }

    private WebhookResult logAndReject(String code, ExternalStatusUpdate update, String reason,
                                       String detail, String source, ExternalCase externalCase) {
        log.warn("Webhook {} ODRZUCONY ({}): {}", code, reason, detail);
        InboundMessageLog entry = new InboundMessageLog();
        entry.setInstitutionCode(code);
        entry.setComplaintId(update.complaintId() != null
                ? update.complaintId()
                : (externalCase != null ? externalCase.getComplaintId() : null));
        entry.setExternalStatus(update.externalStatus());
        entry.setMappedStatus(null);
        entry.setAccepted(false);
        entry.setReason(reason);
        entry.setPayload(jsonOf(update));
        entry.setSource(source);
        entry.setReceivedAt(LocalDateTime.now());
        logRepository.save(entry);
        return new WebhookResult(false, null, reason,
                entry.getComplaintId(), update.externalStatus(), entry.getId());
    }

    private String buildComment(String code, ExternalStatusUpdate update, InstitutionChannels.Spec spec) {
        String institutionLabel = spec != null ? spec.fullName() : code;
        StringBuilder sb = new StringBuilder("[");
        sb.append(code).append("] ").append(institutionLabel);
        sb.append(" — status zewnętrzny: ").append(update.externalStatus());
        if (update.operatorName() != null && !update.operatorName().isBlank()) {
            sb.append(" (").append(update.operatorName()).append(")");
        }
        if (update.officialResponse() != null && !update.officialResponse().isBlank()) {
            sb.append(". ").append(update.officialResponse().trim());
        }
        return sb.toString();
    }

    private static String jsonOf(ExternalStatusUpdate update) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"externalCaseId\":\"").append(update.externalCaseId()).append('"');
        sb.append(",\"complaintId\":").append(update.complaintId());
        sb.append(",\"externalStatus\":\"").append(update.externalStatus()).append('"');
        sb.append(",\"officialResponse\":\"").append(
                update.officialResponse() == null ? "" : update.officialResponse().replace("\"", "'")).append('"');
        sb.append(",\"operatorName\":\"").append(
                update.operatorName() == null ? "" : update.operatorName().replace("\"", "'")).append('"');
        sb.append('}');
        return sb.toString();
    }
}
