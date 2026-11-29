package pl.edu.pwr.io.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.edu.pwr.io.common.InMemoryRateLimiterStore;
import pl.edu.pwr.io.common.RateLimiterStore;

import java.io.IOException;
import java.time.Duration;

/**
 * Rate limiting endpointów uwierzytelniania (Faza 2): ochrona przed brute-force
 * logowania i nadużyciem rotacji tokenów. Limit per IP (kubełek tokenowy);
 * magazyn za portem RateLimiterStore (in-memory albo Redis).
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String PATH_PREFIX = "/api/auth/";

    private final RateLimiterStore rateLimiter;
    private final long capacity;
    private final long refillPerMinute;

    public RateLimitFilter(
            org.springframework.beans.factory.ObjectProvider<RateLimiterStore> rateLimiterStore,
            @Value("${security.rate-limit.auth.capacity:10}") long capacity,
            @Value("${security.rate-limit.auth.refill-per-minute:10}") long refillPerMinute) {
        // ObjectProvider: wycinki testowe @WebMvcTest nie mają magazynu – wtedy
        // samodzielny kubełek in-memory (bean common nadal używany w pełnym kontekście).
        this.rateLimiter = rateLimiterStore.getIfAvailable(InMemoryRateLimiterStore::new);
        this.capacity = capacity;
        this.refillPerMinute = refillPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith(PATH_PREFIX)
                || HttpMethod.OPTIONS.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, @NotNull HttpServletResponse response,
                                    @NotNull FilterChain chain) throws ServletException, IOException {
        String key = "auth:" + clientIp(request);
        boolean allowed = rateLimiter.tryConsume(key, capacity, refillPerMinute, Duration.ofMinutes(1));
        if (!allowed) {
            response.setStatus(429); // SC_TOO_MANY_REQUESTS
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Retry-After", "60");
            response.getWriter().write("{\"error\":\"Zbyt wiele żądań – spróbuj ponownie za chwilę\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    /** IP klienta z X-Forwarded-For (pierwszy hop za proxy nginx) albo remoteAddr. */
    static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
