package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Pojedyncza próba doręczenia zarejestrowana przez odporny pipeline (Faza 5).
 * Każda próba Retry, każde odwołanie przez otwarty CircuitBreaker i każde
 * przekroczenie TimeLimiter (5 s) zostaje rozliczone osobnym wpisem —
 * pełny ślad audytowy niedostępności instytucji.
 */
@Entity
@Table(name = "delivery_attempt")
@Data
@NoArgsConstructor
public class DeliveryAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_id", nullable = false)
    private Long deliveryId;

    /** Numer próby w ramach dostarczenia (1-based). */
    @Column(name = "attempt_no", nullable = false)
    private int attemptNo;

    /** SUCCESS | FAILED | TIMEOUT | CIRCUIT_OPEN | FALLBACK_EMAIL */
    @Column(nullable = false, length = 30)
    private String outcome;

    /** Kod HTTP odpowiedzi (NULL przy błędzie transportowym/timeout). */
    @Column(name = "status_code")
    private Integer statusCode;

    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "attempted_at", nullable = false)
    private LocalDateTime attemptedAt;
}
