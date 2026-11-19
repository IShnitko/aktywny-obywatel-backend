package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentPushClient;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionChannels;
import pl.edu.pwr.io.IntegrationOutbox;
import pl.edu.pwr.io.IntegrationOutboxRepository;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Dostarczenie zgłoszenia do systemu zewnętrznego instytucji — realizacja
 * trzech kanałów integracji (rozdz. 4.5, tab. 4.5, scenariusz S7):
 *
 *  A) REST PULL  (ZDiUM)         — zgłoszenie gotowe do pobrania przez urząd
 *                                 (GET /api/integration/complaints, X-Api-Key);
 *  B) REST PUSH  (ZZM, MPWiK)    — wywołanie wychodzące: CanonicalComplaintPayload
 *                                 + nagłówki X-Api-Key i Idempotency-Key do systemu
 *                                 instytucji (symulator zewnętrzny);
 *  C) EMAIL      (Ekosystem, SM) — strukturyzowane powiadomienie e-mail (WF-26),
 *                                 również jako KANAŁ AWARYJNY po nieudanej wysyłce REST.
 *
 * Każda próba zapisywana jest w rejestrze dostarczeń (outbox, WF-89) z kluczem
 * idempotencji (WF-87, WNF-50), liczbą prób i opisem błędu.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IntegrationDeliveryService {

    private final ComplaintsService complaintsService;
    private final DepartmentRepository departmentRepository;
    private final IntegrationOutboxRepository outboxRepository;
    private final DepartmentPushClient pushClient;
    private final InstitutionSimulatorService simulatorService;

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
        String apiUrl = departmentOpt.map(Department::getApiUrl).orElse(null);
        var specOpt = InstitutionChannels.byFullName(departmentName);

        String code = specOpt.map(InstitutionChannels.Spec::code).orElse(slug(departmentName));
        String idempotencyKey = InstitutionChannels.idempotencyKey(complaintId, code);
        InstitutionChannels.Channel channel = specOpt
                .map(InstitutionChannels.Spec::channel)
                .orElseGet(() -> (apiUrl != null && !apiUrl.isBlank())
                        ? InstitutionChannels.Channel.REST_PUSH
                        : InstitutionChannels.Channel.EMAIL);

        String canonicalPayload = buildCanonicalPayload(complaint, code, idempotencyKey, departmentName, apiUrl);

        return switch (channel) {
            case REST_PUSH -> deliverByPush(complaintId, code, departmentName, apiUrl, idempotencyKey, canonicalPayload, complaint);
            case REST_PULL -> deliverByPull(complaintId, code, departmentName, idempotencyKey, canonicalPayload);
            case EMAIL -> deliverByEmail(complaintId, code, departmentName, departmentOpt, idempotencyKey, complaint, false, canonicalPayload);
        };
    }

    /** Kanał B: wywołanie wychodzące do systemu instytucji (+ fallback e-mail po błędzie). */
    private DeliveryResult deliverByPush(Long complaintId, String code, String departmentName,
                                         String apiUrl, String idempotencyKey, String payload,
                                         ComplaintResponseDto complaint) {
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName, "REST_PUSH", idempotencyKey, payload);

        if (apiUrl == null || apiUrl.isBlank()) {
            entry.setStatus("FAILED");
            entry.setAttempts(1);
            entry.setLastError("Instytucja nie ma skonfigurowanego adresu apiUrl — pominięto wysyłkę REST");
            save(entry);
            deliverByEmail(complaintId, code, departmentName,
                    departmentRepository.findByName(departmentName), idempotencyKey, complaint, true, payload);
            return DeliveryResult.of(entry, "FAILED — brak apiUrl, użyto kanału awaryjnego (e-mail)");
        }

        DepartmentPushClient.PushResult result = pushClient.pushCanonical(apiUrl, buildPayloadMap(payload), idempotencyKey);
        entry.setAttempts(1);
        if (result.ok()) {
            entry.setStatus("DELIVERED");
            entry.setLastError(null);
            save(entry);
            return DeliveryResult.of(entry, "Dostarczono REST PUSH (HTTP " + result.statusCode() + ")");
        }

        entry.setStatus("FAILED");
        entry.setLastError(result.description());
        save(entry);
        log.warn("PUSH do '{}' nieudany ({}): rejestr dostarczeń zapisany, przechodzę na kanał awaryjny e-mail",
                departmentName, result.description());
        deliverByEmail(complaintId, code, departmentName,
                departmentRepository.findByName(departmentName), idempotencyKey, complaint, true, payload);
        return DeliveryResult.of(entry, "FAILED — " + result.description() + " — fallback e-mail");
    }

    /** Kanał A: zgłoszenie gotowe do pobrania przez system urzędu (PULL). */
    private DeliveryResult deliverByPull(Long complaintId, String code, String departmentName,
                                         String idempotencyKey, String payload) {
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName, "REST_PULL", idempotencyKey, payload);
        entry.setStatus("DELIVERED");
        entry.setAttempts(1);
        entry.setLastError(null);
        save(entry);
        return DeliveryResult.of(entry, "Zgłoszenie gotowe do pobrania kanałem REST PULL (X-Api-Key)");
    }

    /** Kanał C: strukturyzowane powiadomienie e-mail (kanał podstawowy lub awaryjny). */
    private DeliveryResult deliverByEmail(Long complaintId, String code, String departmentName,
                                          java.util.Optional<Department> departmentOpt, String idempotencyKey,
                                          ComplaintResponseDto complaint, boolean fallback, String canonicalPayload) {
        String email = departmentOpt.map(Department::getEmail).orElse(null);
        IntegrationOutbox entry = newEntry(complaintId, code, departmentName, "EMAIL",
                idempotencyKey + "-email", buildEmailPayload(complaint, departmentName, email));
        entry.setStatus(fallback ? "FALLBACK_EMAIL" : "DELIVERED");
        entry.setAttempts(1);
        entry.setLastError(null);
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
    private String buildCanonicalPayload(ComplaintResponseDto complaint, String code, String idempotencyKey,
                                         String departmentName, String apiUrl) {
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
        return toJson(payload);
    }

    /** E-mail wg szablonu (kanał awaryjny) — struktura: to / subject / body. */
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

    /** Mapa ładunku dla klienta REST (JSON jako tekst → sparsowany obiekt). */
    private Map<String, Object> buildPayloadMap(String canonicalPayloadJson) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(canonicalPayloadJson, Map.class);
        } catch (Exception e) {
            throw new IllegalStateException("Nie udało się sparsować ładunku kanonicznego", e);
        }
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
