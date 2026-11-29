package pl.edu.pwr.io.community;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class DiscussionWebSocketHandlerTest {
    @Test
    void deliversMessagesOnlyToOpenParticipantsInTheSameDiscussion() throws Exception {
        DiscussionWebSocketHandler handler = new DiscussionWebSocketHandler();
        WebSocketSession first = session("/ws/discussions/42", true);
        WebSocketSession second = session("/ws/discussions/42", true);
        WebSocketSession otherDiscussion = session("/ws/discussions/99", true);
        TextMessage message = new TextMessage("{\"text\":\"hello\"}");

        handler.afterConnectionEstablished(first);
        handler.afterConnectionEstablished(second);
        handler.afterConnectionEstablished(otherDiscussion);
        handler.handleTextMessage(first, message);

        verify(first).sendMessage(message);
        verify(second).sendMessage(message);
        verify(otherDiscussion, never()).sendMessage(any());

        handler.afterConnectionClosed(second, CloseStatus.NORMAL);
        handler.handleTextMessage(first, message);
        verify(second, times(1)).sendMessage(message);
        handler.afterConnectionClosed(first, CloseStatus.NORMAL);
    }

    @Test
    void surfacesDeliveryFailures() throws Exception {
        DiscussionWebSocketHandler handler = new DiscussionWebSocketHandler();
        WebSocketSession session = session("/ws/discussions/42", true);
        doThrow(new IOException("closed")).when(session).sendMessage(any());
        handler.afterConnectionEstablished(session);

        assertThrows(IllegalStateException.class,
                () -> handler.handleTextMessage(session, new TextMessage("message")));
    }

    @Test
    void ignoresMessagesForUnknownDiscussionsAndClosedSessions() throws Exception {
        DiscussionWebSocketHandler handler = new DiscussionWebSocketHandler();
        WebSocketSession unknown = session("/ws/discussions/42", true);
        handler.handleTextMessage(unknown, new TextMessage("ignored"));

        WebSocketSession closed = session("/ws/discussions/42", false);
        handler.afterConnectionEstablished(closed);
        handler.handleTextMessage(closed, new TextMessage("ignored"));
        verify(closed, never()).sendMessage(any());
    }

    @Test
    void rejectsSessionsWithoutAValidDiscussionPath() {
        DiscussionWebSocketHandler handler = new DiscussionWebSocketHandler();
        WebSocketSession noUri = mock(WebSocketSession.class);
        assertThrows(IllegalArgumentException.class, () -> handler.afterConnectionEstablished(noUri));

        WebSocketSession invalidPath = session("/ws/other/42", true);
        assertThrows(IllegalArgumentException.class, () -> handler.afterConnectionEstablished(invalidPath));

        WebSocketSession missingPath = session("ws:opaque", true);
        assertThrows(IllegalArgumentException.class, () -> handler.afterConnectionEstablished(missingPath));
    }

    @Test
    void registersDiscussionEndpoint() {
        DiscussionWebSocketHandler handler = new DiscussionWebSocketHandler();
        DiscussionWebSocketConfig config = new DiscussionWebSocketConfig(handler, new String[]{"http://localhost:5173"});
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class, RETURNS_DEEP_STUBS);

        config.registerWebSocketHandlers(registry);

        verify(registry).addHandler(handler, "/ws/discussions/**");
        verify(registry.addHandler(handler, "/ws/discussions/**")).setAllowedOrigins("http://localhost:5173");
    }

    private WebSocketSession session(String path, boolean open) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create("ws://localhost" + path));
        when(session.isOpen()).thenReturn(open);
        return session;
    }
}
