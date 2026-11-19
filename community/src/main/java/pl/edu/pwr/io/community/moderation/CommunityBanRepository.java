package pl.edu.pwr.io.community.moderation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CommunityBanRepository extends JpaRepository<CommunityBan, Long> {

    /** Najnowsza blokada użytkownika; aktywność sprawdza CommunityBan.isCurrentlyActive(). */
    Optional<CommunityBan> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    List<CommunityBan> findByUserId(Long userId);
}
