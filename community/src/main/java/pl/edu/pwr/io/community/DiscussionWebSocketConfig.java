package pl.edu.pwr.io.community;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class DiscussionWebSocketConfig implements WebSocketConfigurer {
    private final DiscussionWebSocketHandler handler;

    public DiscussionWebSocketConfig(DiscussionWebSocketHandler handler) {
        this.handler = handler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/discussions/**");
    }
}
