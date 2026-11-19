package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IntegrationOutboxRepository extends JpaRepository<IntegrationOutbox, Long> {

    List<IntegrationOutbox> findTop100ByOrderByCreatedAtDesc();

    List<IntegrationOutbox> findByComplaintIdOrderByCreatedAtDesc(Long complaintId);

    Optional<IntegrationOutbox> findFirstByComplaintIdAndInstitutionCodeOrderByCreatedAtDesc(
            Long complaintId, String institutionCode);
}
