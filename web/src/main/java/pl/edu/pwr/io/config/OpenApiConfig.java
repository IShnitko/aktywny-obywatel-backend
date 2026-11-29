package pl.edu.pwr.io.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(title = "Aktywny Obywatel API", version = "v1",
                description = "Dokumentacja API dla aplikacji Aktywny Obywatel. "
                        + "Kontrakt integracyjny /api/v1/integration (Faza 5): "
                        + "grupa „integration-v1”."),
        security = @SecurityRequirement(name = "bearerAuth")
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
@SecurityScheme(
        name = "apiKeyHeader",
        type = SecuritySchemeType.APIKEY,
        in = SecuritySchemeIn.HEADER,
        paramName = "X-Api-Key",
        description = "Klucz API instytucji (integracja: /api/integration, /api/v1/integration)"
)
public class OpenApiConfig {

    /**
     * Faza 5: osobna grupa OpenAPI dla wersjonowanego kontraktu integracji
     * miejskiej /api/v1/integration — czytelna, niezależna dokumentacja dla
     * podłączanych portali / superaplikacji mieszkańca (/v3/api-docs/integrationV1).
     */
    @Bean
    public GroupedOpenApi integrationV1OpenApi() {
        return GroupedOpenApi.builder()
                .group("integration-v1")
                .pathsToMatch("/api/v1/integration/**")
                .build();
    }
}
