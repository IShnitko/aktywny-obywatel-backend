package pl.edu.pwr.io;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class OAuth2ClientCredentialsTokenProvider {
    private final RestClient http = IntegrationRestClientFactory.create();
    private final OutboundUrlPolicy urlPolicy;

    public OAuth2ClientCredentialsTokenProvider(OutboundUrlPolicy urlPolicy) {
        this.urlPolicy = urlPolicy;
    }

    public String accessToken(String tokenUrl, String clientId, String clientSecret, String scope) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        if (scope != null && !scope.isBlank()) {
            form.add("scope", scope);
        }

        Map<String, Object> response = http.post()
                .uri(urlPolicy.validate(tokenUrl))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .headers(headers -> headers.setBasicAuth(clientId, clientSecret))
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        Object accessToken = response == null ? null : response.get("access_token");
        if (!(accessToken instanceof String token) || token.isBlank()) {
            throw new IllegalStateException("OAuth token response has no access_token");
        }
        return token;
    }
}
