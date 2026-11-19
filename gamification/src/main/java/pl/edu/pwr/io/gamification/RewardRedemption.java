package pl.edu.pwr.io.gamification;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** Realizacja nagrody: wygenerowany kod (do QR / przepisania w punkcie) + historia. */
@Entity
@Table(name = "reward_redemptions")
@Data
@NoArgsConstructor
public class RewardRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long rewardId;

    /** Unikalny kod odbioru, np. AO-4F2K-9XQ1. */
    private String code;

    private LocalDateTime createdAt;
}
