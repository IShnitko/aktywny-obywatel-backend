package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.DeliveryPipeline.DeliveryExecution;
import pl.edu.pwr.io.DeliveryPipeline;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionChannels;
import pl.edu.pwr.io.IntegrationOutbox;
import pl.edu.pwr.io.IntegrationOutboxRepository;
import pl.edu.pwr.io.RoutingAdminService;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Dostarczenie zgłoszenia do systemu zewnętrznego instytucji — realizacja
 * kanałów integracji (rozdz. 4.5, tab. 4.5, scenariusz S7):
 *
 *  A) REST PULL  (ZDiUM)         — zgłoszenie gotowe do pobrania przez urząd
 *                                 (GET /api/integration/complaints, X-Api-Key);
 *  B) REST PUSH / OPEN311 (ZZM, MPWiK, adaptery konfigurowane) — wywołanie
 *                                 wychodzące przez ODPORNY PIPELINE (Faza 5:
 *                                 CircuitBreaker per instytucja, Retry z backoff+jitter,
 *                                 TimeLimiter 5 s, automatyczny fallback e-mail);
 *  C) EMAIL      (Ekosystem, SM) — strukturyzowane powiadomienie e-mail (WF-26),
 *                                 również jako KANAŁ AWARYJNY po nieudanej wysyłce REST.
 *
 * Faza 5: orkiestracja delegowana do routing.DeliveryPipeline — kanoniczny rejestr
 * dostarczeń (delivery + delivery_attempt z kluczem idempotencji WF-87/WNF-50,
 * pełna rozliczalność prób). integration_outbox pozostaje PODGLĄDEM dla inspektora
 * integracji S7 (Mirror: status końcowy, liczba prób, ostatni błąd).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IntegrationDeliveryService {

    private final ComplaintsService complaintsService;
    private final DepartmentRepository departmentRepository;
    private final IntegrationOutboxRepository outboxRepository;
    private final DeliveryPipeline deliveryPipeline;
    private final InstitutionSimulatorService simulatorService;
    private final RoutingAdminService routingAdminService;

    /**
     * Faza 6: metryki integracji (Micrometer). Registry wstrzykiwany automatycznie
     * przez Spring Boot (starter-actuator); null możliwy tylko poza kontekstem.
     */
    private final MeterRegistry meterRegistry;

    /** Reakcja na routing (automatyczny i ręczny) — dostarczenie do instytucji. */
    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        try {
            deliver(event.complaintId(), event.departmentName());
        } catch (Exception e) {
            log.error("Dostarczenie zgłoszenia #{} do '{}' nie powiodło się: {}",
                    event.complaintId(), event.departmentName(), e.getMessage(), e);
        }
    }

    /**
     * Dostarczenie zgłoszenia do instytucji zgodnie z kanałem rejestracji.
     * Wywoływane asynchronicznie po routingu oraz synchronicznie przy ponowieniu
     * wysyłki z rejestru dostarczeń (ta sama metoda = ten sam Idempotency-Key).
     */
    public DeliveryResult deliver(Long complaintId, String departmentName) {
        ComplaintResponseDto complaint = complaintsService.getById(complaintId);
        var departmentOpt = departmentRepository.findByName(departmentName);
        Department department = departmentOpt.orElse(null);
        String apiUrl = departmentOpt.map(Department::getApiUrl).orElse(null);
        var specOpt = InstitutionChannels.byFullName(departmentName);

        String code = specOpt.map(InstitutionChannels.Spec::code).orElse(slug(departmentName));
        String idempotencyKey = InstitutionChannels.idempotencyKey(complaintId, code);
        InstitutionChannels.Channel channel = specOpt
                .map(InstitutionChannels.Spec::channel)
                .orElseGet(() -> (apiUrl != null && !apiUrl.isBlank())
                        ? InstitutionChannels.Channel.REST_PUSH
                        : InstitutionChannels.Channel.EMAIL);

        Map<String, Object> canonical = buildCanonicalPayload(complaint, code, idempotencyKey, departmentName, apiUrl);

        // Faza 6: metryki dostarczenia — timer + licznik z tagami
        // institution / channel / result (Prometheus: integration_delivery_*).
        Timer.Sample sample = meterRegistry != null ? Timer.start(meterRegistry) : null;
        DeliveryResult result = switch (channel) {
            case REST_PUSH -> deliverViaPipeline(complaintId, code, departmentName, apiUrl, department,
                    idempotencyKey, canonical, complaint);
            case REST_PULL -> deliverByPull(complaintId, code, departmentName, idempotencyKey, canonical);
            case EMAIL -> deliverByEmail(complaintId, code, departmentName, department,
                    idempotencyKey, canonical, complaint, false);
        };
        recordDeliveryMetrics(sample, code, result.entry().getChannel(), result.entry().getStatus());
        return result;
    }

    /** Faza 6: integration.deliveries.total + integration.delivery.duration (tagi institution/channel/result). */
    private void recordDeliveryMetrics(Timer.Sample sample, String institutionCode, String channel, String result) {
        if (meterRegistry == null) {
            return; // poza kontekstem Spring (testy jednostkowe)
        }
        if (sample != null) {
            sample.stop(Timer.builder("integration.delivery.duration")
                    .description("Czas dostarczenia zgłoszenia do instytucji")
                    .tags("institution", institutionCode, "channel", channel, "result", result)
                    .register(meterRegistry));
        }
        io.micrometer.core.instrument.Counter.builder("integration.deliveries.total")
                .tags("institution", institutionCode, "channel", channel, "result", result)
                .description("Liczba prób dostarczenia zgłoszeń do instytucji")
                .register(meterRegistry)
                .increment();
    }

    /**
     * Kanał B / OPEN311: wywołanie wychodzące przez odporny pipeline (Faza 5) —
     * Resilience4j (CB per instytucja, Retry backoff+jitter, TimeLimiter 5 s),
     * automatyczny fallback e-mail po wyczerpaniu prób, pełna rozliczalność
     * prób w delivery_attempt. Wynik MIRROROWANY do integration_outbox (inspektor S7).
     */
    private DeliveryResult deliverViaPipeline(Long complaintId, String code, String departmentName,
                                              String apiUrl, Department department,
                                              String idempotencyKey, Map<String, Object> canonical,
                                              ComplaintResponseDto complaint) {
        DeliveryPipeline.DeliveryCommand command = new DeliveryPipeline.DeliveryCommand(
                department != null ? department.getId() : null,
                complaintId,
                code,
                departmentName,
                apiUrl,
                department != null ? department.getEmail() : null,
                canonical,
                "[Zgłoszenie #" + complaint.id() + "] " + complaint.title(),
                buildEmailBody(complaint),
                null,
                department != null ? department.getOutboundCredentialsEnc() : null);

        DeliveryExecution execution = deliveryPipeline.deliver(command);
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName,
                "REST_PUSH".equals(execution.adapter()) ? "REST_PUSH" : execution.channel(),
                idempotencyKey, toJson(canonical));
        entry.setChannel(execution.channel());
        entry.setStatus(execution.status());
        entry.setAttempts(execution.attempts());
        entry.setLastError(execution.lastError());
        save(entry);
        log.info("Pipeline dostarczeń (zgłoszenie #{} → '{}'): {} (prób: {})",
                complaintId, departmentName, execution.status(), execution.attempts());
        return DeliveryResult.of(entry, execution.message());
    }

    /** Kanał A: zgłoszenie gotowe do pobrania przez system urzędu (PULL). */
    private DeliveryResult deliverByPull(Long complaintId, String code, String departmentName,
                                         String idempotencyKey, Map<String, Object> canonical) {
        DeliveryPipeline.DeliveryCommand command = new DeliveryPipeline.DeliveryCommand(
                null, complaintId, code, departmentName, null, null, canonical, null, null, null, null);
        DeliveryExecution execution = deliveryPipeline.recordLocalDelivery(command, null);
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName, "REST_PULL",
                idempotencyKey, toJson(canonical));
        entry.setStatus("DELIVERED");
        entry.setAttempts(1);
        entry.setLastError(null);
        save(entry);
        return DeliveryResult.of(entry, "Zgłoszenie gotowe do pobrania kanałem REST PULL (X-Api-Key)");
    }

    /** Kanał C: strukturyzowane powiadomienie e-mail (kanał podstawowy lub awaryjny). */
    private DeliveryResult deliverByEmail(Long complaintId, String code, String departmentName,
                                          Department department, String idempotencyKey,
                                          Map<String, Object> canonical, ComplaintResponseDto complaint,
                                          boolean fallback) {
        String email = department != null ? department.getEmail() : null;
        DeliveryPipeline.DeliveryCommand command = new DeliveryPipeline.DeliveryCommand(
                department != null ? department.getId() : null,
                complaintId, code, departmentName, null, email, canonical,
                "[Zgłoszenie #" + complaint.id() + "] " + complaint.title(),
                buildEmailBody(complaint),
                null,
                department != null ? department.getOutboundCredentialsEnc() : null);
        DeliveryExecution execution = deliveryPipeline.deliver(command);
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName, "EMAIL",
                idempotencyKey + "-email", buildEmailPayload(complaint, departmentName, email));
        entry.setStatus(execution.status());
        entry.setAttempts(1);
        entry.setLastError(execution.status().startsWith("FAILED") ? execution.lastError() : null);
        save(entry);
        String note = fallback
                ? "Kanał awaryjny (fallback e-mail, WF-26) zarejestrowany"
                : "Wysłano e-mail do " + (email != null ? email : "(brak adresu)");
        return DeliveryResult.of(entry, note);
    }

    // ------------------------------------------------------------------
    // Ładunki
    // ------------------------------------------------------------------

    /** CanonicalComplaintPayload — kanoniczna model zgłoszenia dla systemów zewnętrznych. */
    private Map<String, Object> buildCanonicalPayload(ComplaintResponseDto complaint, String code,
                                                      String idempotencyKey, String departmentName,
                                                      String apiUrl) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("complaintId", complaint.id());
        payload.put("idempotencyKey", idempotencyKey);
        payload.put("title", complaint.title());
        payload.put("description", complaint.description());
        payload.put("category", complaint.category());
        payload.put("address", complaint.address() != null ? complaint.address().displayName() : null);
        payload.put("latitude", complaint.address() != null ? complaint.address().latitude() : null);
        payload.put("longitude", complaint.address() != null ? complaint.address().longitude() : null);
        payload.put("urgent", Boolean.TRUE.equals(complaint.urgent()));
        payload.put("photoUrl", complaint.firstAttachmentId() != null
                ? "/api/complaints/" + complaint.id() + "/attachments/" + complaint.firstAttachmentId() + "/download"
                : null);
        payload.put("department", departmentName);
        payload.put("institutionCode", code);
        payload.put("institutionApiUrl", apiUrl);
        payload.put("routedAt", LocalDateTime.now().toString());
        return payload;
    }

    /** Treść wiadomości e-mail (kanał podstawowy/awaryjny, WF-26). */
    private String buildEmailBody(ComplaintResponseDto complaint) {
        return "Szanowni Państwo,\n\nprzekazujemy zgłoszenie mieszkańca"
                + (Boolean.TRUE.equals(complaint.urgent()) ? " OZNACZONE JAKO PILNE" : "")
                + ":\n\nTytuł: " + complaint.title()
                + "\nKategoria: " + complaint.category()
                + "\nAdres: " + (complaint.address() != null ? complaint.address().displayName() : "—")
                + "\nOpis: " + complaint.description()
                + "\n\nZgłoszenie dostępne jest w portalu: /zgloszenie/" + complaint.id()
                + "\n\n— Portal Aktywny Obywatel (kanał awaryjny e-mail)";
    }

    /** E-mail wg szablonu (kanał awaryjny) — struktura: to / subject / body (podgląd w inspektorze). */
    private String buildEmailPayload(ComplaintResponseDto complaint, String departmentName, String email) {
        Map<String, Object> mail = new LinkedHashMap<>();
        mail.put("channel", "EMAIL_FALLBACK");
        mail.put("to", email != null ? email : "(brak adresu e-mail instytucji)");
        if (complaint != null) {
            mail.put("subject", "[Zgłoszenie #" + complaint.id() + "] " + complaint.title());
            mail.put("body", "Szanowni Państwo,\n\nprzekazujemy zgłoszenie mieszkańca"
                    + (Boolean.TRUE.equals(complaint.urgent()) ? " OZNACZONE JAKO PILNE" : "")
                    + ":\n\nTytuł: " + complaint.title()
                    + "\nKategoria: " + complaint.category()
                    + "\nAdres: " + (complaint.address() != null ? complaint.address().displayName() : "—")
                    + "\nOpis: " + complaint.description()
                    + "\n\nZgłoszenie dostępne jest w portalu: /zgloszenie/" + complaint.id()
                    + "\n\n— Portal Aktywny Obywatel (kanał awaryjny e-mail)");
        } else {
            mail.put("subject", "Powiadomienie awaryjne — niedostępny kanał REST");
            mail.put("body", "Wysyłka REST do systemu instytucji nie powiodła się."
                    + " Po przywróceniu łączności prosimy o pobranie zgłoszenia kanałem REST"
                    + " lub ręczne ponowienie wysyłki w rejestrze dostarczeń.");
        }
        return toJson(mail);
    }

    private static String toJson(Map<String, Object> payload) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter()
                    .writeValueAsString(payload);
        } catch (Exception e) {
            return String.valueOf(payload);
        }
    }

    private static IntegrationOutbox newEntry(Long complaintId, String code, String departmentName,
                                              String channel, String idempotencyKey, String payload) {
        IntegrationOutbox entry = new IntegrationOutbox();
        entry.setComplaintId(complaintId);
        entry.setInstitutionCode(code);
        entry.setInstitutionName(departmentName);
        entry.setChannel(channel);
        entry.setIdempotencyKey(idempotencyKey);
        entry.setPayload(payload);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setUpdatedAt(LocalDateTime.now());
        return entry;
    }

    private void save(IntegrationOutbox entry) {
        entry.setUpdatedAt(LocalDateTime.now());
        outboxRepository.save(entry);
    }

    private static String slug(String departmentName) {
        String s = departmentName == null ? "other" : departmentName.trim().toUpperCase();
        return s.length() > 12 ? s.substring(0, 12) : s;
    }

    public record DeliveryResult(IntegrationOutbox entry, String message) {
        public static DeliveryResult of(IntegrationOutbox entry, String message) {
            return new DeliveryResult(entry, message);
        }
    }
}
