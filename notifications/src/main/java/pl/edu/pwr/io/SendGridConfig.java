package pl.edu.pwr.io;

import com.sendgrid.SendGrid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SendGridConfig {

    @Value("${sendgrid.api-key:}")
    private String apiKey;

    @Bean
    @ConditionalOnProperty(name = "sendgrid.api-key")
    public SendGrid sendGrid() {
        return new SendGrid(apiKey);
    }
}
