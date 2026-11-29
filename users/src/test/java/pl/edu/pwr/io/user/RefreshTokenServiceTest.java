package pl.edu.pwr.io.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("RefreshTokenService – rotacja, odwołanie i wykrycie ponownego użycia")
class RefreshTokenServiceTest {

    private RefreshTokenRepository tokens;
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        tokens = mock(RefreshTokenRepository.class);
        service = new RefreshTokenService(tokens, mock(UserRepository.class), 1209600);
        when(tokens.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokens.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private RefreshToken activeToken(Long userId, UUID family, String hash) {
        RefreshToken token = new RefreshToken();
        token.setId(1L);
        token.setUserId(userId);
        token.setTokenFamily(family);
        token.setTokenHash(hash);
        token.setExpiresAt(Instant.now().plusSeconds(3600));
        token.setCreatedAt(Instant.now());
        return token;
    }

    @Test
    @DisplayName("Wydanie tokena zapisuje wyłącznie SHA-256, nie surowy token")
    void issueStoresOnlyHash() {
        RefreshTokenService.IssuedToken issued = service.issue(7L, "UA", "iphash");

        assertNotNull(issued.rawToken());
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(captor.capture());
        RefreshToken saved = captor.getValue();
        assertEquals(RefreshTokenService.hashToken(issued.rawToken()), saved.getTokenHash());
        assertNotEquals(issued.rawToken(), saved.getTokenHash());
        assertEquals(7L, saved.getUserId());
        assertTrue(saved.isActive());
    }

    @Test
    @DisplayName("Rotacja aktywnego tokena odwołuje stary i łączy go z nowym")
    void rotateReplacesActiveToken() {
        UUID family = UUID.randomUUID();
        RefreshTokenService.IssuedToken first = service.issue(7L, null, null);
        RefreshToken stored = activeToken(7L, family, RefreshTokenService.hashToken(first.rawToken()));
        when(tokens.findByTokenHash(RefreshTokenService.hashToken(first.rawToken())))
                .thenReturn(Optional.of(stored));

        RefreshTokenService.RotationResult result = service.rotate(first.rawToken(), null, null);

        assertTrue(result.success());
        assertFalse(result.reuseDetected());
        assertEquals(7L, result.userId());
        assertNotNull(stored.getRevokedAt());
        assertNotNull(stored.getReplacedByHash());
        assertEquals(family, stored.getTokenFamily());
    }

    @Test
    @DisplayName("Ponowne użycie odwołanego tokena unieważnia całą rodzinę")
    void reuseOfRevokedTokenRevokesFamily() {
        UUID family = UUID.randomUUID();
        RefreshTokenService.IssuedToken first = service.issue(7L, null, null);
        String hash = RefreshTokenService.hashToken(first.rawToken());
        RefreshToken stored = activeToken(7L, family, hash);
        stored.setRevokedAt(Instant.now().minusSeconds(10)); // już odwołany (użyty wcześniej)
        when(tokens.findByTokenHash(hash)).thenReturn(Optional.of(stored));
        RefreshToken sibling = activeToken(7L, family, "other-hash");
        when(tokens.findByTokenFamily(family)).thenReturn(List.of(stored, sibling));

        RefreshTokenService.RotationResult result = service.rotate(first.rawToken(), null, null);

        assertFalse(result.success());
        assertTrue(result.reuseDetected());
        assertNotNull(sibling.getRevokedAt());
    }

    @Test
    @DisplayName("Nieznany token → odmowa bez skutków ubocznych")
    void unknownTokenFails() {
        when(tokens.findByTokenHash(any())).thenReturn(Optional.empty());

        RefreshTokenService.RotationResult result = service.rotate("no-such-token", null, null);

        assertFalse(result.success());
        assertFalse(result.reuseDetected());
        verify(tokens, never()).save(any());
    }

    @Test
    @DisplayName("revokeAllForUser odwołuje wyłącznie aktywne tokeny")
    void revokeAllRevokesOnlyActive() {
        RefreshToken active = activeToken(7L, UUID.randomUUID(), "h1");
        RefreshToken alreadyRevoked = activeToken(7L, UUID.randomUUID(), "h2");
        alreadyRevoked.setRevokedAt(Instant.now().minusSeconds(5));
        when(tokens.findByUserId(7L)).thenReturn(List.of(active, alreadyRevoked));

        service.revokeAllForUser(7L);

        assertNotNull(active.getRevokedAt());
        assertNotNull(alreadyRevoked.getRevokedAt());
    }
}
