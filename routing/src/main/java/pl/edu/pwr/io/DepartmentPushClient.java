package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Wysyła (PUSH) zgłoszenie do zewnętrznego systemu urzędu na adres apiUrl wydziału.
 * Uwierzytelnia się kluczem wychodzącym (X-Api-Key) - osobnym od klucza przychodzącego.
 */
@Component
@Slf4j
public class DepartmentPushClient {

    private final RestClient http = RestClient.create();
    private final String outboundKey;

    public DepartmentPushClient(@Value("${integration.outbound-api-key:}") String outboundKey) {
        this.outboundKey = outboundKey;
    }

    /**
     * @return true jeśli wysłano poprawnie; false przy błędzie lub braku apiUrl.
     */
    public boolean push(String apiUrl, Map<String, Object> payload) {
        if (apiUrl == null || apiUrl.isBlank()) {
            return false; // wydział nie ma skonfigurowanego API -> pomijamy (zostaje email)
        }
        try {
            http.post()
                    .uri(apiUrl)
                    .header("X-Api-Key", outboundKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("PUSH: wysłano zgłoszenie #{} do {}", payload.get("complaintId"), apiUrl);
            return true;
        } catch (Exception e) {
            log.error("PUSH: błąd wysyłki do {}: {}", apiUrl, e.getMessage());
            return false;
        }
    }
}
