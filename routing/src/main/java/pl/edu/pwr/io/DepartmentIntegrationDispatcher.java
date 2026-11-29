package pl.edu.pwr.io;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class DepartmentIntegrationDispatcher {
    private final DepartmentPushClient restPushClient;
    private final Open311GeoReportClient open311Client;
    private final Environment environment;
    private final CircuitBreaker open311CircuitBreaker = CircuitBreaker.ofDefaults("departmentOpen311");

    public boolean push(Department department, Map<String, Object> payload) {
        if ("REST_PUSH".equals(department.getIntegrationType())) {
            return restPushClient.push(department.getApiUrl(), payload);
        }
        if ("OPEN311_GEOREPORT_V2".equals(department.getIntegrationType())) {
            return pushOpen311(department, payload);
        }
        log.warn("Unsupported integration type for department {}", department.getName());
        return false;
    }

    private boolean pushOpen311(Department department, Map<String, Object> payload) {
        String secretReference = department.getOauthSecretReference();
        String secret = secretReference == null
                ? null
                : environment.getProperty("integration.oauth.secrets." + secretReference);
        if (department.getApiUrl() == null
                || department.getOauthTokenUrl() == null
                || department.getOauthClientId() == null
                || secret == null
                || department.getOpen311ServiceCode() == null) {
            log.warn("Open311 configuration is incomplete for department {}", department.getName());
            return false;
        }

        Object complaintId = payload.get("complaintId");
        String description = "Complaint #" + complaintId + " (" + payload.get("category") + ")";
        Open311GeoReportClient.Open311Request request = new Open311GeoReportClient.Open311Request(
                department.getOpen311ServiceCode(),
                description,
                String.valueOf(payload.getOrDefault("address", "")),
                "",
                "",
                "complaint:" + complaintId + ":OPEN311");
        try {
            return open311CircuitBreaker.executeSupplier(() -> open311Client.submit(
                    department.getApiUrl(),
                    department.getOauthTokenUrl(),
                    department.getOauthClientId(),
                    secret,
                    department.getOauthScope(),
                    request));
        } catch (CallNotPermittedException | RestClientException | IllegalArgumentException | IllegalStateException e) {
            log.error("Open311 delivery failed for department {}: {}", department.getName(), e.getMessage());
            return false;
        }
    }
}
