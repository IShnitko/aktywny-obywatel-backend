package pl.edu.pwr.io.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Rotacja tokenów odświeżania (Faza 2): krótki access token (JWT w cookie
 * HttpOnly) + długi refresh token przechowywany w bazie jako SHA-256.
 *
 * Zasady bezpieczeństwa:
 *  - każde użycie tokena rotuje go (stary → revoked, nowy w tej samej rodzinie);
 *  - ponowne użycie odwołanego tokena (reuse) unieważnia CAŁĄ rodzinę — przerwanie
 *    ataku polegającego na kradzieży tokena i wyścigu z jego właścicielem;
 *  - odwołanie wszystkich tokenów użytkownika: logout, zmiana hasła, ban konta.
 */
@Service
@Slf4j
public class RefreshTokenService {

    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final long refreshTtlSeconds;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(
            RefreshTokenRepository tokens,
            UserRepository users,
            @Value("${security.refresh-ttl-seconds:1209600}") long refreshTtlSeconds) {
        this.tokens = tokens;
        this.users = users;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    /** Wynik wydania tokena: surowy token trafia wyłącznie do ciasteczka HttpOnly. */
    public record IssuedToken(String rawToken, Instant expiresAt) {}

    /**
     * Wynik rotacji; reuse=true oznacza wykrycie ponownego użycia (rodzina unieważniona),
     * issued – nowy token rodziny (tylko przy success=true).
     */
    public record RotationResult(Long userId, boolean success, boolean reuseDetected, IssuedToken issued) {

        public static RotationResult failure(Long userId, boolean reuse) {
            return new RotationResult(userId, false, reuse, null);
        }
    }

    /** Wydanie pierwszego tokena nowej rodziny (login, OIDC, refresh po utracie rodziny). */
    @Transactional
    public IssuedToken issue(Long userId, String userAgent, String ipHash) {
        UUID family = UUID.randomUUID();
        return issueInFamily(userId, family, userAgent, ipHash);
    }

    /**
     * Rotacja: wymiana aktywnego tokena na nowy w tej samej rodzinie.
     * Token nieznany → odmowa. Token odwołany → reuse → unieważnienie rodziny.
     */
    @Transactional
    public RotationResult rotate(String rawToken, String userAgent, String ipHash) {
        String hash = hashToken(rawToken);
        RefreshToken current = tokens.findByTokenHash(hash).orElse(null);
        if (current == null) {
            return RotationResult.failure(null, false);
        }
        if (!current.isActive()) {
            // Ponowne użycie (reuse): token był już zamieniony lub odwołany.
            // Neutralizujemy całą rodzinę tokenów użytkownika.
            revokeFamily(current.getTokenFamily(), "reuse-detection");
            log.warn("Refresh token reuse detected for user {} – rodzina {} unieważniona",
                    current.getUserId(), current.getTokenFamily());
            return RotationResult.failure(current.getUserId(), true);
        }
        IssuedToken next = issueInFamily(current.getUserId(), current.getTokenFamily(), userAgent, ipHash);
        current.setRevokedAt(Instant.now());
        current.setReplacedByHash(hashToken(next.rawToken()));
        tokens.save(current);
        return new RotationResult(current.getUserId(), true, false, next);
    }

    /** Logout: odwołanie konkretnego tokena (jeśli nadal aktywny). */
    @Transactional
    public void revoke(String rawToken) {
        tokens.findByTokenHash(hashToken(rawToken))
                .filter(RefreshToken::isActive)
                .ifPresent(token -> {
                    token.setRevokedAt(Instant.now());
                    tokens.save(token);
                });
    }

    /** Ban konta / zmiana hasła: odwołanie wszystkich aktywnych tokenów użytkownika. */
    @Transactional
    public void revokeAllForUser(Long userId) {
        List<RefreshToken> active = tokens.findByUserId(userId).stream()
                .filter(RefreshToken::isActive)
                .toList();
        active.forEach(token -> token.setRevokedAt(Instant.now()));
        tokens.saveAll(active);
        if (!active.isEmpty()) {
            log.info("Odwołano {} tokenów odświeżania użytkownika {}", active.size(), userId);
        }
    }

    /** Liczba aktywnych sesji (refresh tokenów) użytkownika — raportowanie RODO (Faza 4). */
    @Transactional(readOnly = true)
    public long activeSessionsFor(Long userId) {
        return tokens.findByUserId(userId).stream()
                .filter(RefreshToken::isActive)
                .count();
    }

    private IssuedToken issueInFamily(Long userId, UUID family, String userAgent, String ipHash) {
        byte[] raw = new byte[64];
        random.nextBytes(raw);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenFamily(family);
        token.setTokenHash(hashToken(rawToken));
        token.setExpiresAt(Instant.now().plus(refreshTtlSeconds, ChronoUnit.SECONDS));
        token.setCreatedAt(Instant.now());
        token.setUserAgent(truncate(userAgent, 255));
        token.setIpHash(truncate(ipHash, 64));
        tokens.save(token);
        return new IssuedToken(rawToken, token.getExpiresAt());
    }

    private void revokeFamily(UUID family, String reason) {
        List<RefreshToken> familyTokens = tokens.findByTokenFamily(family);
        familyTokens.stream()
                .filter(RefreshToken::isActive)
                .forEach(token -> token.setRevokedAt(Instant.now()));
        tokens.saveAll(familyTokens);
    }

    /** SHA-256 hex – szybki hash dla wyszukiwania po indeksie unikalnym. */
    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 niedostępny", e);
        }
    }

    /** Hash IP do audytu rotacji – bez zapisu pełnego adresu (RODO, Faza 4). */
    public static String hashIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        return hashToken(ip).substring(0, 32);
    }

    public Optional<Long> userIdForRawToken(String rawToken) {
        return tokens.findByTokenHash(hashToken(rawToken)).map(RefreshToken::getUserId);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
