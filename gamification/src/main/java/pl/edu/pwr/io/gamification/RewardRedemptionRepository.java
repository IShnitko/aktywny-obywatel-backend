package pl.edu.pwr.io.gamification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RewardRedemptionRepository extends JpaRepository<RewardRedemption, Long> {

    List<RewardRedemption> findByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByCode(String code);
}
