package pl.edu.pwr.io.observability;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Rejestracja filtra korelacji (Faza 6) z najwyższym priorytetem —
 * traceId jest w MDC już na etapie logów warstwy bezpieczeństwa.
 * Jawny FilterRegistrationBean (zamiast @Component na filtrze) — kontrola
 * kolejności i pojedyncza rejestracja.
 */
@Configuration
public class ObservabilityConfig {

    @Bean
    public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilterRegistration() {
        FilterRegistrationBean<CorrelationIdFilter> registration =
                new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setName("correlationIdFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
