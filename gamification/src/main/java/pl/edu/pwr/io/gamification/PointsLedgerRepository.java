package pl.edu.pwr.io.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PointsLedgerRepository extends JpaRepository<PointsLedger, Long> {

    Optional<PointsLedger> findFirstByUserIdAndReasonAndRefId(Long userId, String reason, Long refId);

    List<PointsLedger> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("SELECT COALESCE(SUM(l.amount), 0) FROM PointsLedger l WHERE l.userId = :userId")
    long sumByUserId(@Param("userId") Long userId);

    /** Suma punktów wszystkich użytkowników — do wyliczenia rankingu w serwisie. */
    @Query("SELECT l.userId, COALESCE(SUM(l.amount), 0) FROM PointsLedger l GROUP BY l.userId")
    List<Object[]> sumPointsPerUser();
}
