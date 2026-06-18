package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface RoutingRuleRepository extends JpaRepository<RoutingRule, Long> {
    Optional<RoutingRule> findByCategory(String category);
}
