package pl.edu.pwr.io.community;

import pl.edu.pwr.io.community.MessageDto;

/**
 * Port rozgłaszania nowych wiadomości dyskusji (WF-44). Zdefiniowany w module community,
 * implementowany w warstwie web przez WebSocket/STOMP (kanał /topic/complaints/{id}/messages).
 * Dzięki temu moduł domeny nie zależy od Spring Messaging (WNF-42, WNF-47).
 */
public interface DiscussionBroadcaster {

    void broadcast(MessageDto message);
}
