package pl.edu.pwr.io.gamification;

import java.time.LocalDateTime;
import java.util.List;

/** Publiczne DTO modułu gamifikacji — API typu używane przez moduł web. */
public final class GamificationDtos {

    private GamificationDtos() {
    }

    /** Żądanie ręcznego przyznania punktów (np. po głosowaniu lub check-inie). */
    public record AwardRequest(String reason, Long refId, Long targetUserId) {
    }

    public record PointsBalanceDto(long balance, int rank, long usersWithPoints) {
    }

    public record LedgerEntryDto(Long id, String reason, int amount, Long refId, LocalDateTime createdAt) {
    }

    public record RewardDto(Long id, String name, String description, String icon, int costPkt, boolean active) {
    }

    public record RedemptionDto(Long id, Long rewardId, String rewardName, String rewardIcon,
                                int costPkt, String code, LocalDateTime createdAt) {
    }

    /** Wiersz rankingu mieszkańców — dane uzupełniane w module web (nazwisko, dzielnica). */
    public record LeaderboardUserDto(Long userId, String firstName, String lastName, String district,
                                     long solvedProblems, long participations, long organizedInitiatives,
                                     long points) {
    }

    /** Wiersz rankingu dzielnic — liczba rozwiązywanych problemów i akcji sąsiedzkich. */
    public record LeaderboardDistrictDto(String district, long totalComplaints, long resolvedComplaints,
                                         long initiativesCompleted, double resolutionRate) {
    }

    /** Bezpieczne odczyty list — pomocnicze konwersje. */
    public static List<RewardDto> toRewardDtos(List<Reward> rewards) {
        return rewards.stream()
                .map(r -> new RewardDto(r.getId(), r.getName(), r.getDescription(), r.getIcon(),
                        r.getCostPkt(), r.isActive()))
                .toList();
    }
}
