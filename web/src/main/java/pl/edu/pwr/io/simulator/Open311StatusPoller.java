package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintStatus;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.Delivery;
import pl.edu.pwr.io.DeliveryRepository;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionCredentialsCipher;
import pl.edu.pwr.io.InstitutionIntegration;
import pl.edu.pwr.io.InstitutionIntegrationRepository;
import pl.edu.pwr.io.OAuthClientCredentialsTokenProvider;
import pl.edu.pwr.io.Open311Adapter;
import pl.edu.pwr.io.RoutingService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Okresowy POLLING statusów zewnętrznych dla adaptera Open311 GeoReport v2 (Faza 5).
 *
 * Dla każdego doręczenia OPEN311 (DELIVERED z referencją service_request_id):
 *  1. GET /georeport/v2/requests/{id}.{fmt} w systemie instytucji,
 *  2. status zewnętrzny (open/closed/…) → mapowanie słownikiem instytucji
 *     (StatusMappingService, WF-85; fallback: słownik OPEN311),
 *  3. walidacja przejścia kanonicznego (bez cofnięcia w tył),
 *  4. zmiana statusu w portalu z komentarzem źródłowym + wpis w dzienniku
 *     komunikatów przychodzących (inbound_message_log).
 *
 * Temporyzacja per dostarczenie: poll_interval_minutes z konfiguracji instytucji
 * (updated_at delivery jako znacznik ostatniego odpytania).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class Open311StatusPoller {

    private final DeliveryRepository deliveryRepository;
    private final InstitutionIntegrationRepository integrationRepository;
    private final DepartmentRepository departmentRepository;
    private final InstitutionCredentialsCipher credentialsCipher;
    private final OAuthClientCredentialsTokenProvider oauthProvider;
    private final Open311Adapter open311Adapter;
    private final StatusMappingService statusMapping;
    private final ComplaintsService complaintsService;
    private final RoutingService routingService;
    private final InboundMessageLogRepository inboundLogRepository;
    private final ExternalCaseRepository caseRepository;

    @Value("${integration.open311.poll-enabled:true}")
    private boolean pollEnabled;

    @Scheduled(
            fixedDelayString = "${integration.open311.poll-delay-ms:60000}",
            initialDelayString = "${integration.open311.poll-initial-delay-ms:20000}")
    public void pollOpen311Statuses() {
        if (!pollEnabled) {
            return;
        }
        List<Delivery> queue = deliveryRepository
                .findByChannelAndStatusAndExternalRefIsNotNull("OPEN311", "DELIVERED");
        if (queue.isEmpty()) {
            return;
        }
        log.debug("Open311 polling: {} dostarczeń w kolejce", queue.size());
        for (Delivery delivery : queue) {
            try {
                pollOne(delivery);
            } catch (Exception e) {
                log.warn("Open311 polling: dostarczenie #{} (zgłoszenie #{}): {}",
                        delivery.getId(), delivery.getComplaintId(), e.getMessage());
            }
        }
    }

    @Transactional
    public void pollOne(Delivery delivery) {
        InstitutionIntegration cfg = resolveConfig(delivery);
        if (cfg == null || !cfg.isPollEnabled()) {
            return;
        }
        // Per-delivery rate limit: poll_interval_minutes od ostatniego odpytania
        LocalDateTime nextPollAt = (delivery.getUpdatedAt() != null ? delivery.getUpdatedAt() : LocalDateTime.now())
                .plusMinutes(Math.max(cfg.getPollIntervalMinutes(), 1));
        if (LocalDateTime.now().isBefore(nextPollAt)) {
            return;
        }

        Department department = departmentRepository.findByName(delivery.getInstitutionName()).orElse(null);
        String apiUrl = department != null ? department.getApiUrl() : null;
        if (apiUrl == null || apiUrl.isBlank()) {
            return;
        }
        boolean oauth = "OAUTH_CC".equals(cfg.getAuthType());
        String bearerToken = oauth ? oauthProvider.getAccessToken(
                cfg.getTokenUrl(), cfg.getClientId(), resolveSecret(cfg), cfg.getScope()) : null;

        boolean xml = "XML".equalsIgnoreCase(cfg.getPayloadFormat());
        Open311Adapter.StatusResult result = open311Adapter.fetchServiceRequest(
                apiUrl, xml ? "XML" : "JSON", delivery.getExternalRef(), bearerToken);
        delivery.setUpdatedAt(LocalDateTime.now());
        deliveryRepository.save(delivery);

        if (!result.ok()) {
            log.debug("Open311 polling: '{}' → brak statusu ({})", delivery.getExternalRef(), result.detail());
            return;
        }

        String code = delivery.getInstitutionCode();
        // Mapowanie: słownik instytucji (WF-85), fallback na słownik OPEN311
        String mapped = statusMapping.map(code, result.externalStatus());
        if (mapped == null) {
            mapped = statusMapping.map("OPEN311", result.externalStatus());
        }
        if (mapped == null) {
            log.debug("Open311 polling: nieznany status zewnętrzny '{}' instytucji {}",
                    result.externalStatus(), code);
            return;
        }

        ComplaintResponseDto complaint = complaintsService.getById(delivery.getComplaintId());
        String current = complaint.status() != null ? complaint.status().name() : "ROUTED";
        if (!statusMapping.isTransitionAllowed(current, mapped)) {
            log.debug("Open311 polling: niedozwolone przejście {} → {} (zgłoszenie #{}), pomijam",
                    current, mapped, delivery.getComplaintId());
            return;
        }
        if (mapped.equals(current)) {
            return; // bez zmiany
        }

        String comment = "[Open311] " + delivery.getInstitutionName()
                + " — status zewnętrzny: " + result.externalStatus()
                + (result.statusNotes() != null && !result.statusNotes().isBlank()
                        ? ". " + result.statusNotes() : "");

        final String targetStatus = mapped;
        complaintsService.changeStatusByDepartment(delivery.getComplaintId(),
                ComplaintStatus.valueOf(targetStatus), delivery.getInstitutionName(),
                department.getEmail(), comment);

        delivery.setExternalStatus(result.externalStatus());
        delivery.setUpdatedAt(LocalDateTime.now());
        deliveryRepository.save(delivery);

        // Aktualizacja sprawy w symulatorze zewnętrznym (jeśli istnieje — spójność inspektora S7)
        caseRepository.findByInstitutionCodeAndComplaintId(code, delivery.getComplaintId())
                .ifPresent(c -> {
                    c.setExternalStatus(result.externalStatus());
                    c.setCanonicalStatus(targetStatus);
                    c.setUpdatedAt(LocalDateTime.now());
                    caseRepository.save(c);
                });

        InboundMessageLog entry = new InboundMessageLog();
        entry.setInstitutionCode(code);
        entry.setComplaintId(delivery.getComplaintId());
        entry.setExternalStatus(result.externalStatus());
        entry.setMappedStatus(mapped);
        entry.setAccepted(true);
        entry.setReason("OPEN311_POLL");
        entry.setPayload("{\"service_request_id\":\"" + delivery.getExternalRef()
                + "\",\"status\":\"" + result.externalStatus() + "\",\"status_notes\":"
                + jsonQuote(result.statusNotes()) + "}");
        entry.setSource("OPEN311_POLL");
        entry.setReceivedAt(LocalDateTime.now());
        inboundLogRepository.save(entry);

        log.info("Open311 polling: zgłoszenie #{}: '{}' → {} ({})",
                delivery.getComplaintId(), result.externalStatus(), mapped, code);
    }

    private InstitutionIntegration resolveConfig(Delivery delivery) {
        return departmentRepository.findByName(delivery.getInstitutionName())
                .flatMap(dept -> integrationRepository.findByDepartmentId(dept.getId()))
                .orElse(null);
    }

    private String resolveSecret(InstitutionIntegration cfg) {
        if (cfg.getCredentialsEnc() == null || cfg.getCredentialsEnc().isBlank()) {
            return null;
        }
        try {
            String json = credentialsCipher.decrypt(cfg.getCredentialsEnc());
            try {
                var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
                String secret = node.path("clientSecret").asText(null);
                return secret != null && !secret.isBlank() ? secret : json;
            } catch (Exception ignore) {
                return json;
            }
        } catch (Exception e) {
            log.error("Open311 polling: nie udało się odszyfrować sekretu: {}", e.getMessage());
            return null;
        }
    }

    private static String jsonQuote(String value) {
        if (value == null) return "null";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "'").replace("\n", " ") + "\"";
    }
}
