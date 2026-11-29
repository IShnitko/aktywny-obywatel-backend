package pl.edu.pwr.io;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.URI;

@Component
public class Open311GeoReportClient {
    private final RestClient http = IntegrationRestClientFactory.create();
    private final OutboundUrlPolicy urlPolicy;
    private final OAuth2ClientCredentialsTokenProvider tokenProvider;

    public Open311GeoReportClient(
            OutboundUrlPolicy urlPolicy,
            OAuth2ClientCredentialsTokenProvider tokenProvider) {
        this.urlPolicy = urlPolicy;
        this.tokenProvider = tokenProvider;
    }

    public boolean submit(
            String requestsUrl,
            String tokenUrl,
            String clientId,
            String clientSecret,
            String scope,
            Open311Request request) {
        URI endpoint = urlPolicy.validate(requestsUrl);
        String accessToken = tokenProvider.accessToken(tokenUrl, clientId, clientSecret, scope);

        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("service_code", request.serviceCode());
        form.add("description", request.description());
        form.add("address_string", request.address());
        form.add("lat", request.latitude());
        form.add("long", request.longitude());

        http.post()
                .uri(endpoint)
                .header("Authorization", "Bearer " + accessToken)
                .header("Idempotency-Key", request.idempotencyKey())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .toBodilessEntity();
        return true;
    }

    public record Open311Request(
            String serviceCode,
            String description,
            String address,
            String latitude,
            String longitude,
            String idempotencyKey
    ) {}
}
