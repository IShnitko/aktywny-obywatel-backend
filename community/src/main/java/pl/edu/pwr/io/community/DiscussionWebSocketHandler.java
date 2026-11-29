package pl.edu.pwr.io.community;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.net.URI;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class DiscussionWebSocketHandler extends TextWebSocketHandler {
    private final ConcurrentMap<String, Set<WebSocketSession>> discussions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        discussions.computeIfAbsent(discussionId(session), ignored -> ConcurrentHashMap.newKeySet())
                .add(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Set<WebSocketSession> participants = discussions.get(discussionId(session));
        if (participants == null) {
            return;
        }

        for (WebSocketSession participant : participants) {
            synchronized (participant) {
                if (participant.isOpen()) {
                    try {
                        participant.sendMessage(message);
                    } catch (IOException e) {
                        throw new IllegalStateException("Unable to deliver discussion message", e);
                    }
                }
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String discussionId = discussionId(session);
        Set<WebSocketSession> participants = discussions.get(discussionId);
        if (participants != null) {
            participants.remove(session);
            if (participants.isEmpty()) {
                discussions.remove(discussionId, participants);
            }
        }
    }

    private String discussionId(WebSocketSession session) {
        URI uri = session.getUri();
        if (uri == null) {
            throw new IllegalArgumentException("Discussion WebSocket session has no URI");
        }
        String path = uri.getPath();
        String prefix = "/ws/discussions/";
        if (path == null || !path.startsWith(prefix) || path.length() == prefix.length()) {
            throw new IllegalArgumentException("Invalid discussion WebSocket path");
        }
        return path.substring(prefix.length());
    }
}
