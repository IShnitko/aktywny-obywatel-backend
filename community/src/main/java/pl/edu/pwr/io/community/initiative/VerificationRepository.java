package pl.edu.pwr.io.community.initiative;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VerificationRepository extends JpaRepository<Verification, Long> {

    Optional<Verification> findByReportIdAndUserId(Long reportId, Long userId);

    List<Verification> findByReportId(Long reportId);

    long countByReportIdAndDecision(Long reportId, Verification.VerificationDecision decision);
}
