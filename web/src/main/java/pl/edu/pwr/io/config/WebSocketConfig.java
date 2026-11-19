package pl.edu.pwr.io.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import pl.edu.pwr.io.community.DiscussionBroadcaster;
import pl.edu.pwr.io.community.MessageDto;

import java.util.List;

/**
 * Dyskusja na żywo (WF-44, WNF-18, WNF-19, WNF-26): WebSocket/STOMP z prostym
 * brokerem wbudowanym w Spring (WNF-47). Sesja STOMP jest uwierzytelniana tokenem
 * JWT w nagłówku CONNECT; WebSocket służy wyłącznie do rozgłaszania – wysyłka
 * wiadomości idzie przez REST, więc walidacja i autoryzacja są w jednym miejscu.
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    public static final String TOPIC_PREFIX = "/topic/complaints/";
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor =
                        MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor != null && StompCommand.CONNECT.equals(accessor.getCommand())) {
                    authenticateConnect(accessor);
                }
                return message;
            }
        });
    }

    /** Uwierzytelnienie sesji STOMP tokenem JWT (WNF-26). */
    private void authenticateConnect(StompHeaderAccessor accessor) {
        List<String> authorization = accessor.getNativeHeader("Authorization");
        if (authorization == null || authorization.isEmpty() || !authorization.get(0).startsWith("Bearer ")) {
            throw new IllegalArgumentException("Brak tokenu uwierzytelniającego");
        }
        String token = authorization.get(0).substring(7);
        String email = jwtService.extractSubject(token);
        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
        if (!jwtService.isTokenValid(token, userDetails.getUsername())) {
            throw new IllegalArgumentException("Token uwierzytelniający jest nieprawidłowy");
        }
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        accessor.setUser(authentication);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    /** Adapter portu rozgłaszania: moduł community publikuje DTO, warstwa web wysyła na /topic. */
    @Bean
    public DiscussionBroadcaster discussionBroadcaster(
            org.springframework.messaging.simp.SimpMessagingTemplate messaging) {
        return (MessageDto message) -> messaging.convertAndSend(
                TOPIC_PREFIX + message.complaintId() + "/messages", message);
    }

    /** Zbudowanie nazwy kanału dla zgłoszenia – używane też po stronie frontu. */
    public static String topicFor(Long complaintId) {
        return TOPIC_PREFIX + complaintId + "/messages";
    }
}
