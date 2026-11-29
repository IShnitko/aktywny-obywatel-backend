package pl.edu.pwr.io.community;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class DiscussionWebSocketConfig implements WebSocketConfigurer {
    private final DiscussionWebSocketHandler handler;
    private final String[] allowedOrigins;

    public DiscussionWebSocketConfig(
            DiscussionWebSocketHandler handler,
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String[] allowedOrigins) {
        this.handler = handler;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/discussions/**").setAllowedOrigins(allowedOrigins);
    }
}
