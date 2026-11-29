package pl.edu.pwr.io;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class DepartmentPullClient {
    private final RestClient http = IntegrationRestClientFactory.create();
    private final OutboundUrlPolicy urlPolicy;

    public DepartmentPullClient(OutboundUrlPolicy urlPolicy) {
        this.urlPolicy = urlPolicy;
    }

    public String pull(String apiUrl, String apiKey) {
        return http.get()
                .uri(urlPolicy.validate(apiUrl))
                .header("X-Api-Key", apiKey)
                .retrieve()
                .body(String.class);
    }
}
