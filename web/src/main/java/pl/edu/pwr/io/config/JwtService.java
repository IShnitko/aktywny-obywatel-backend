package pl.edu.pwr.io.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long defaultTtlSeconds;
    private final long apiTtlSeconds;

    public JwtService(
            @Value("${jwt.secret:}") String secret,
            @Value("${jwt.default-ttl-seconds:3600}") long defaultTtlSeconds,
            @Value("${jwt.api-ttl-seconds:2592000}") long apiTtlSeconds
            ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "jwt.secret (env JWT_SECRET) must be set to at least 32 characters");
        }
        signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.defaultTtlSeconds = defaultTtlSeconds;
        this.apiTtlSeconds = apiTtlSeconds;
    }

    public String generateToken(String email, boolean apiToken) {
        long ttlSeconds = apiToken ? apiTtlSeconds : defaultTtlSeconds;
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(ttlSeconds);

        return Jwts.builder()
                .subject(email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .claim("api", apiToken)
                .signWith(signingKey)
                .compact();
    }

    public boolean isTokenValid(String token, String email) {
        String tokenSubject = extractSubject(token);
        return tokenSubject.equals(email) && !isTokenExpired(token);
    }

    public String extractSubject(String token) {
        return extractAllClaims(token).getSubject();
    }

    private boolean isTokenExpired(String token) {
        return extractAllClaims(token).getExpiration().before(new Date());
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}