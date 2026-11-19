package pl.edu.pwr.io.community;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.common.BusinessException;

import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;

import pl.edu.pwr.io.community.message.MessageType;
import pl.edu.pwr.io.community.moderation.CommunityBan;
import pl.edu.pwr.io.community.moderation.CommunityBanRepository;
import pl.edu.pwr.io.community.CommunityParams;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.community.UserDirectory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Dyskusja: limity, edycja, usuwanie logiczne, gość (WF-42…WF-49, WNF-29, WNF-30). */
class DiscussionServiceTest {

    private DiscussionMessageRepository messages;
    private CommunityBanRepository bans;
    private UserDirectory users;
    private CommunityParamsService params;
    private DiscussionBroadcaster broadcaster;
    private DiscussionService service;

    @BeforeEach
    void setUp() {
        messages = mock(DiscussionMessageRepository.class);
        bans = mock(CommunityBanRepository.class);
        users = mock(UserDirectory.class);
        params = mock(CommunityParamsService.class);
        broadcaster = mock(DiscussionBroadcaster.class);
        service = new DiscussionService(messages, bans, users, params, broadcaster);
        when(params.get()).thenReturn(CommunityParams.defaults());
        when(users.findByIds(any())).thenReturn(Map.of());
        when(messages.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Zapis bez logowania → 401 (WNF-30)")
    void writeRequiresAuthentication() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.assertCanWrite(null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    @DisplayName("Zablokowany użytkownik nie pisze (WF-78, WNF-30)")
    void bannedUserCannotWrite() {
        CommunityBan ban = new CommunityBan();
        ban.setUserId(2L);
        ban.setUntil(LocalDateTime.now().plusDays(1));
        when(bans.findFirstByUserIdOrderByCreatedAtDesc(2L)).thenReturn(Optional.of(ban));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.assertCanWrite(2L));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    @DisplayName("Limit 10 wiadomości na minutę → 429 (WNF-29)")
    void messageRateLimit() {
        when(messages.countByAuthorIdAndCreatedAtAfter(eq(1L), any())).thenReturn(10L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.postMessage(10L, 1L, "Hej", null));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
    }

    @Test
    @DisplayName("Odpowiedź tylko w obrębie tej samej dyskusji (WF-48)")
    void replyMustStayInSameDiscussion() {
        DiscussionMessage parent = new DiscussionMessage();
        parent.setComplaintId(99L);
        when(messages.findById(5L)).thenReturn(Optional.of(parent));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.postMessage(10L, 1L, "Odpowiedź", 5L));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    @DisplayName("Publikacja wiadomości rozgłasza przez WebSocket (WF-44)")
    void postBroadcasts() {
        MessageDto dto = service.postMessage(10L, 1L, "Hej", null);
        assertEquals(MessageType.USER, dto.type());
        verify(broadcaster).broadcast(dto);
    }

    @Test
    @DisplayName("Edycja tylko autora i tylko 15 minut (WF-46)")
    void editWindowAndAuthorCheck() {
        DiscussionMessage old = new DiscussionMessage();
        old.setComplaintId(10L);
        old.setAuthorId(1L);
        old.setContent("stare");
        old.setCreatedAt(LocalDateTime.now().minusMinutes(20));
        when(messages.findById(5L)).thenReturn(Optional.of(old));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.edit(5L, 1L, "nowe"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.edit(5L, 3L, "nowe"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatus());
    }

    @Test
    @DisplayName("Usunięcie logiczne czyści treść (WF-47)")
    void deleteIsLogical() {
        DiscussionMessage message = new DiscussionMessage();
        message.setComplaintId(10L);
        message.setAuthorId(1L);
        message.setContent("do usunięcia");
        when(messages.findById(5L)).thenReturn(Optional.of(message));

        MessageDto dto = service.delete(5L, 1L);

        assertTrue(dto.deleted());
        assertNull(dto.content());
        assertNull(message.getContent());
    }

    @Test
    @DisplayName("Gość widzi tylko liczbę wiadomości (WF-42)")
    void guestSeesOnlyCount() {
        when(messages.countByComplaintIdAndHiddenFalseAndDeletedFalse(10L)).thenReturn(7L);
        assertEquals(7L, service.countVisible(10L));
    }

    @Test
    @DisplayName("Strona wiadomości: kursor i rozmiar 30 (WF-45)")
    void pageUsesCursor() {
        when(messages.findPage(eq(10L), isNull(), any())).thenReturn(List.of());
        DiscussionService.MessagesPage page = service.getPage(10L, null);
        assertTrue(page.messages().isEmpty());
        assertNull(page.nextCursor());
    }
}
