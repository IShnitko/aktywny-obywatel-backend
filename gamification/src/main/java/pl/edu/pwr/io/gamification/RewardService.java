package pl.edu.pwr.io.gamification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Sklep nagród: lista katalogu, wymiana punktów na nagrodę (z kontrolą salda
 * i wygenerowaniem unikalnego kodu odbioru) oraz historia realizacji.
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class RewardService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RewardRepository rewards;
    private final RewardRedemptionRepository redemptions;
    private final PointsService pointsService;

    @Transactional(readOnly = true)
    public List<Reward> listActive() {
        return rewards.findByActiveTrueOrderByCostPktAsc();
    }

    /**
     * Wymiana punktów: weryfikacja salda, zapis realizacji z unikalnym kodem
     * oraz ujemna księgowanie w księdze punktów (atomowo w jednej transakcji).
     */
    public GamificationDtos.RedemptionDto redeem(Long userId, Long rewardId) {
        Reward reward = rewards.findById(rewardId)
                .orElseThrow(() -> new BusinessException("Nagroda nie istnieje", HttpStatus.NOT_FOUND));
        if (!reward.isActive()) {
            throw new BusinessException("Nagroda jest niedostępna", HttpStatus.CONFLICT);
        }

        long balance = pointsService.balance(userId);
        if (balance < reward.getCostPkt()) {
            throw new BusinessException(
                    "Za mało punktów — potrzebujesz jeszcze " + (reward.getCostPkt() - balance) + " pkt",
                    HttpStatus.CONFLICT);
        }

        RewardRedemption redemption = new RewardRedemption();
        redemption.setUserId(userId);
        redemption.setRewardId(reward.getId());
        redemption.setCode(generateUniqueCode());
        redemption.setCreatedAt(LocalDateTime.now());
        RewardRedemption saved = redemptions.save(redemption);

        // Wydatek: ujemna kwota, refId = id realizacji (gwarantuje unikalność wpisu)
        PointsLedger spend = PointsLedger.of(userId, PointsReason.REDEEM.name(),
                -reward.getCostPkt(), saved.getId());
        pointsService.saveLedgerEntry(spend);

        log.info("User {} redeemed reward '{}' for {} pkt (code {})",
                userId, reward.getName(), reward.getCostPkt(), saved.getCode());
        return toDto(saved, reward);
    }

    @Transactional(readOnly = true)
    public List<GamificationDtos.RedemptionDto> redemptionsFor(Long userId) {
        return redemptions.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(r -> toDto(r, rewards.findById(r.getRewardId()).orElse(null)))
                .toList();
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String code = "AO-" + randomBlock() + "-" + randomBlock();
            if (!redemptions.existsByCode(code)) {
                return code;
            }
        }
        throw new BusinessException("Nie udało się wygenerować kodu nagrody — spróbuj ponownie", HttpStatus.CONFLICT);
    }

    private String randomBlock() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private GamificationDtos.RedemptionDto toDto(RewardRedemption redemption, Reward reward) {
        return new GamificationDtos.RedemptionDto(
                redemption.getId(),
                redemption.getRewardId(),
                reward != null ? reward.getName() : "Nagroda",
                reward != null ? reward.getIcon() : "🎁",
                reward != null ? reward.getCostPkt() : 0,
                redemption.getCode(),
                redemption.getCreatedAt());
    }
}
