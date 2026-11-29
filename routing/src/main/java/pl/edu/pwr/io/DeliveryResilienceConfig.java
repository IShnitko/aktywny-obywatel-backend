package pl.edu.pwr.io;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Konfiguracja Resilience4j dla odpornego pipeline'u dostarczeń (Faza 5).
 *
 *  CircuitBreaker PER-INSTYTUCJA (inst-<code>): niedostępność jednej instytucji
 *   nie zatrzymuje kolejki pozostałych — każda ma własne okno błędów, własny
 *   stan OPEN/HALF-OPEN i własny czas oczekiwania (60 s).
 *  Retry: exponential backoff + JITTER (ofExponentialRandomBackoff: bazowy
 *   interwał 500 ms, mnożnik 2.0, randomizacja 0.5) — rozprasza obciążenie
 *   po wypadku masowym (thundering herd).
 *  TimeLimiter: twarde 5 s na całą próbę (scenariusz S7 „Opóźnienie (>5 s)").
 */
@Configuration
public class DeliveryResilienceConfig {

    /* ===================== CircuitBreaker (per instytucja) ===================== */

    @Bean
    public CircuitBreakerConfig deliveryCircuitBreakerConfig(
            @Value("${resilience.delivery.cb.sliding-window-size:8}") int slidingWindowSize,
            @Value("${resilience.delivery.cb.minimum-number-of-calls:4}") int minimumNumberOfCalls,
            @Value("${resilience.delivery.cb.failure-rate-threshold:50}") float failureRateThreshold,
            @Value("${resilience.delivery.cb.wait-open-seconds:60}") long waitOpenSeconds,
            @Value("${resilience.delivery.cb.half-open-calls:3}") int halfOpenCalls) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(slidingWindowSize)
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(Duration.ofSeconds(waitOpenSeconds))
                .permittedNumberOfCallsInHalfOpenState(halfOpenCalls)
                // Liczymy wyłącznie błędy dostępności (transport/timeout/5xx);
                // błędy konfiguracji i 4xx klienta nie otwierają obwodu.
                .recordExceptions(DeliveryPipeline.DeliveryTransportException.class)
                .ignoreExceptions(DeliveryPipeline.DeliveryNonRetryableException.class)
                .build();
    }

    @Bean
    public CircuitBreakerRegistry deliveryCircuitBreakerRegistry(CircuitBreakerConfig config) {
        return CircuitBreakerRegistry.of(config);
    }

    /* ===================== Retry (exponential backoff + jitter) ===================== */

    @Bean
    public RetryConfig deliveryRetryConfig(
            @Value("${resilience.delivery.retry.max-attempts:3}") int maxAttempts,
            @Value("${resilience.delivery.retry.initial-backoff-ms:500}") long initialBackoffMs,
            @Value("${resilience.delivery.retry.multiplier:2.0}") double multiplier,
            @Value("${resilience.delivery.retry.jitter-factor:0.5}") double jitterFactor) {
        return RetryConfig.custom()
                .maxAttempts(maxAttempts)
                // Exponential backoff z randomizacją (jitter): interwał = base * mult^(n-1)
                // ± randomizationFactor * interwał — chroni przed skoordynowanym powtórzeniem.
                .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(
                        initialBackoffMs, multiplier, jitterFactor))
                .retryOnException(e -> e instanceof DeliveryPipeline.DeliveryTransportException)
                .build();
    }

    @Bean
    public RetryRegistry deliveryRetryRegistry(RetryConfig config) {
        return RetryRegistry.of(config);
    }

    /* ===================== TimeLimiter (5 s) ===================== */

    @Bean
    public TimeLimiterConfig deliveryTimeLimiterConfig(
            @Value("${resilience.delivery.time-limiter-ms:5000}") long timeLimiterMs) {
        return TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofMillis(timeLimiterMs))
                .cancelRunningFuture(true)
                .build();
    }

    @Bean
    public TimeLimiterRegistry deliveryTimeLimiterRegistry(TimeLimiterConfig config) {
        return TimeLimiterRegistry.of(config);
    }

    /* ===================== Wątki wykonawcze ===================== */

    /** Pula robocza dla wywołań wychodzących (TimeLimiter anuluje zadanie po 5 s).
     *  Faza 6 (poprawka uruchomienia): oba beany pasują typowo do ExecutorService —
     *  worker jest @Primary; scheduler jest wstrzykiwany jednoznacznie po typie
     *  ScheduledExecutorService. */
    @org.springframework.context.annotation.Primary
    @Bean(destroyMethod = "shutdown")
    public ExecutorService deliveryWorkerExecutor(
            @Value("${resilience.delivery.executor-pool-size:8}") int poolSize) {
        return Executors.newFixedThreadPool(Math.max(poolSize, 4), r -> {
            Thread t = new Thread(r, "delivery-worker");
            t.setDaemon(true);
            return t;
        });
    }

    /** Scheduler harmonogramu timeoutów TimeLimiter. */
    @Bean(destroyMethod = "shutdown")
    public ScheduledExecutorService deliveryTimeLimiterScheduler() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "delivery-tl-scheduler");
            t.setDaemon(true);
            return t;
        });
        return scheduler;
    }
}
