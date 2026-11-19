package pl.edu.pwr.io.community.initiative;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PledgeRepository extends JpaRepository<Pledge, Long> {

    Optional<Pledge> findByResourceIdAndUserId(Long resourceId, Long userId);

    List<Pledge> findByResourceId(Long resourceId);

    List<Pledge> findByResourceIdIn(List<Long> resourceIds);
}
