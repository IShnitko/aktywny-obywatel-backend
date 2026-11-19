package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.gamification.GamificationDtos;
import pl.edu.pwr.io.gamification.PointsService;
import pl.edu.pwr.io.gamification.RewardService;
import pl.edu.pwr.io.stats.StatsService;

import java.util.List;

/**
 * Punkty, sklep nagród i rankingi (gamifikacja portalu). Odczyt rankingu
 * publiczny; saldo, historia, przyznawanie i wymiana wymagają zalogowania.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Gamifikacja", description = "Punkty Aktywnego Obywatela, nagrody i rankingi")
public class GamificationController {

    private final PointsService pointsService;
    private final RewardService rewardService;
    private final StatsService statsService;
    private final CurrentUserResolver currentUser;

    // ---------- Punkty ----------

    @GetMapping("/api/points/balance")
    @Operation(summary = "Saldo punktów zalogowanego użytkownika wraz z miejscem w rankingu")
    public ResponseEntity<GamificationDtos.PointsBalanceDto> balance() {
        return ResponseEntity.ok(pointsService.balanceWithRank(currentUser.requireUserId()));
    }

    @GetMapping("/api/points/history")
    @Operation(summary = "Historia księgi punktów zalogowanego użytkownika")
    public ResponseEntity<List<GamificationDtos.LedgerEntryDto>> history() {
        return ResponseEntity.ok(pointsService.history(currentUser.requireUserId()));
    }

    @PostMapping("/api/points/award")
    @Operation(summary = "Przyznanie punktów za akcję (głos, udział, organizacja). Idempotentne.")
    public ResponseEntity<GamificationDtos.PointsBalanceDto> award(
            @RequestBody GamificationDtos.AwardRequest request) {
        Long userId = currentUser.requireUserId();
        pointsService.awardForAction(
                userId,
                request.reason(),
                request.refId(),
                request.targetUserId(),
                currentUser.isModeratorOrAdmin());
        return ResponseEntity.ok(pointsService.balanceWithRank(userId));
    }

    // ---------- Sklep nagród ----------

    @GetMapping("/api/rewards")
    @Operation(summary = "Katalog aktywnych nagród (publiczny)")
    public ResponseEntity<List<GamificationDtos.RewardDto>> rewards() {
        return ResponseEntity.ok(GamificationDtos.toRewardDtos(rewardService.listActive()));
    }

    @GetMapping("/api/rewards/mine")
    @Operation(summary = "Historia wymian nagród zalogowanego użytkownika")
    public ResponseEntity<List<GamificationDtos.RedemptionDto>> myRedemptions() {
        return ResponseEntity.ok(rewardService.redemptionsFor(currentUser.requireUserId()));
    }

    @PostMapping("/api/rewards/{id}/redeem")
    @Operation(summary = "Wymiana punktów na nagrodę — generuje unikalny kod odbioru")
    public ResponseEntity<GamificationDtos.RedemptionDto> redeem(@PathVariable Long id) {
        return ResponseEntity.ok(rewardService.redeem(currentUser.requireUserId(), id));
    }

    // ---------- Rankingi ----------

    @GetMapping("/api/leaderboard/users")
    @Operation(summary = "Ranking mieszkańców wg punktów (publiczny)")
    public ResponseEntity<List<GamificationDtos.LeaderboardUserDto>> leaderboardUsers(
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(statsService.topUsers(Math.min(Math.max(limit, 1), 50)));
    }

    @GetMapping("/api/leaderboard/districts")
    @Operation(summary = "Ranking dzielnic Wrocławia (publiczny)")
    public ResponseEntity<List<GamificationDtos.LeaderboardDistrictDto>> leaderboardDistricts() {
        List<GamificationDtos.LeaderboardDistrictDto> list = statsService.districts().stream()
                .map(d -> new GamificationDtos.LeaderboardDistrictDto(
                        d.district(), d.total(), d.resolved(), d.initiativesCompleted(), d.resolutionRate()))
                .toList();
        return ResponseEntity.ok(list);
    }
}
