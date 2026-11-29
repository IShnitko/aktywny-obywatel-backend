package pl.edu.pwr.io.common;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Domyślna implementacja w pamięci procesu (token bucket).
 * Kubełki bezczynne dłużej niż 1 godzinę są usuwane leniwie, by magazyn nie rósł
 * bez ograniczeń przy rotujących kluczach (IP sesji).
 */
@Component
public class InMemoryRateLimiterStore implements RateLimiterStore {

    private static final Duration IDLE_EVICT_AFTER = Duration.ofHours(1);

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    public boolean tryConsume(String key, long capacity, long refillTokens, Duration refillPeriod) {
        long now = System.nanoTime();
        Bucket bucket = buckets.compute(key, (k, existing) -> {
            if (existing == null) {
                return new Bucket(capacity, capacity, now);
            }
            long elapsed = now - existing.lastRefillNanos;
            long periodNanos = refillPeriod.toNanos();
            if (periodNanos > 0 && elapsed >= periodNanos) {
                long periods = elapsed / periodNanos;
                long refill = periods * refillTokens;
                existing.tokens = Math.min(capacity, existing.tokens + refill);
                existing.lastRefillNanos += periods * periodNanos;
            }
            return existing;
        });
        // Leniwie porządkujemy nieaktywne kubełki (co najwyżej co ~1000 żądań).
        if ((bucket.evictionProbe = (bucket.evictionProbe + 1) % 1024) == 0) {
            long cutoff = now - IDLE_EVICT_AFTER.toNanos();
            Iterator<Map.Entry<String, Bucket>> it = buckets.entrySet().iterator();
            while (it.hasNext()) {
                Bucket candidate = it.next().getValue();
                if (candidate.tokens == capacity && (now - candidate.lastRefillNanos) > cutoff) {
                    it.remove();
                }
            }
        }
        if (bucket.tokens <= 0) {
            return false;
        }
        bucket.tokens--;
        return true;
    }

    /** Prosty kubełek: liczba tokenów + czas ostatniego uzupełnienia. */
    private static final class Bucket {
        private long tokens;
        private long lastRefillNanos;
        private int evictionProbe;

        private Bucket(long tokens, long capacity, long lastRefillNanos) {
            this.tokens = Math.min(tokens, capacity);
            this.lastRefillNanos = lastRefillNanos;
        }
    }
}
