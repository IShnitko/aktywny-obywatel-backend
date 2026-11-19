package pl.edu.pwr.io.community.moderation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ModerationActionRepository extends JpaRepository<ModerationAction, Long> {
    List<ModerationAction> findTop50ByOrderByPerformedAtDesc();
}
