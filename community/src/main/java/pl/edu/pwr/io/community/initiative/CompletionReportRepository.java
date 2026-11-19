package pl.edu.pwr.io.community.initiative;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CompletionReportRepository extends JpaRepository<CompletionReport, Long> {
    Optional<CompletionReport> findFirstByInitiativeIdOrderByCreatedAtDesc(Long initiativeId);
}
