package pl.edu.pwr.io.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.common.RateLimiterStore;

import java.time.Duration;

/**
 * Adapter Redis dla rate-limitera (Faza 2) – licznik w stałym oknie czasowym,
 * wspólny dla wszystkich instancji aplikacji. Aktywowany wyłącznie właściwością
 * security.rate-limit.store=redis (domyślnie in-memory).
 */
@Component
@Primary
@ConditionalOnProperty(name = "security.rate-limit.store", havingValue = "redis")
public class RedisRateLimiterStore implements RateLimiterStore {

    private final StringRedisTemplate redis;

    public RedisRateLimiterStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean tryConsume(String key, long capacity, long refillTokens, Duration refillPeriod) {
        String redisKey = "ao:ratelimit:" + key;
        // Stałe okno: licznik rośnie do limitu, wygasa po okresie uzupełniania.
        Long current = redis.opsForValue().increment(redisKey);
        if (current != null && current == 1L) {
            redis.expire(redisKey, refillPeriod.toSeconds() > 0 ? refillPeriod : Duration.ofSeconds(60));
        }
        return current != null && current <= capacity;
    }
}
