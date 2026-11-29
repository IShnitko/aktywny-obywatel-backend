package pl.edu.pwr.io.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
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
import org.springframework.web.socket.server.HandshakeInterceptor;
import pl.edu.pwr.io.community.DiscussionBroadcaster;
import pl.edu.pwr.io.community.MessageDto;

import java.util.List;
import java.util.Map;

/**
 * Dyskusja na żywo (WF-44, WNF-18, WNF-19, WNF-26): WebSocket/STOMP z prostym
 * brokerem wbudowanym w Spring (WNF-47). Sesja STOMP jest uwierzytelniana
 * (Faza 2) ciasteczkiem sesyjnym ao_access z handshake SockJS – frontend nie ma
 * już dostępu do tokena (HttpOnly), więc nie przesyła nagłówka Authorization;
 * dla wstecznej zgodności nagłówek Bearer pozostaje obsługiwany.
 * WebSocket służy wyłącznie do rozgłaszania – wysyłka wiadomości idzie przez REST,
 * więc walidacja i autoryzacja są w jednym miejscu.
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    public static final String TOPIC_PREFIX = "/topic/complaints/";
    public static final String SESSION_ATTR_EMAIL = "ao.authEmail";
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .addInterceptors(authHandshakeInterceptor())
                .withSockJS();
    }

    /** Handshake: uwierzytelnienie ciasteczka ao_access i przekazanie e-maila do sesji WS. */
    private HandshakeInterceptor authHandshakeInterceptor() {
        return new HandshakeInterceptor() {
            @Override
            public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                           org.springframework.web.socket.WebSocketHandler wsHandler,
                                           Map<String, Object> attributes) {
                if (request instanceof ServletServerHttpRequest servletRequest) {
                    String token = AuthCookieService.cookieValue(
                            servletRequest.getServletRequest(), AuthCookieService.ACCESS_COOKIE);
                    if (token == null) {
                        return true; // autoryzacja w preSend (CONNECT) – też z nagłówka
                    }
                    try {
                        String email = jwtService.extractSubject(token);
                        if (email != null) {
                            attributes.put(SESSION_ATTR_EMAIL, email);
                        }
                    } catch (RuntimeException ignored) {
                        // nieważny token – CONNECT odrzuci sesję bez uwierzytelnienia
                    }
                }
                return true;
            }

            @Override
            public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                       org.springframework.web.socket.WebSocketHandler wsHandler,
                                       Exception exception) {
                // brak działań po handshake
            }
        };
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

    /** Uwierzytelnienie sesji STOMP (Faza 2): ciasteczko z handshake, fallback na nagłówek. */
    private void authenticateConnect(StompHeaderAccessor accessor) {
        String email = (String) accessor.getSessionAttributes().get(SESSION_ATTR_EMAIL);

        List<String> authorization = accessor.getNativeHeader("Authorization");
        if (email == null && authorization != null && !authorization.isEmpty()
                && authorization.get(0).startsWith("Bearer ")) {
            String token = authorization.get(0).substring(7);
            try {
                email = jwtService.extractSubject(token);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Token uwierzytelniający jest nieprawidłowy");
            }
        }

        if (email == null) {
            throw new IllegalArgumentException("Brak uwierzytelnienia sesji STOMP");
        }
        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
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
