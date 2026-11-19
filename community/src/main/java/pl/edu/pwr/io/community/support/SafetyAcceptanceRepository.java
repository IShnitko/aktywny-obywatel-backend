package pl.edu.pwr.io.community.support;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SafetyAcceptanceRepository extends JpaRepository<SafetyAcceptance, Long> {
    boolean existsByUserIdAndRulesVersion(Long userId, String rulesVersion);
}
