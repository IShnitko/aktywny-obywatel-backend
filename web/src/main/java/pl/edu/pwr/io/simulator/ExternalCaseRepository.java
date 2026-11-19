package pl.edu.pwr.io.simulator;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExternalCaseRepository extends JpaRepository<ExternalCase, Long> {

    List<ExternalCase> findByInstitutionCodeOrderByReceivedAtDesc(String institutionCode);

    Optional<ExternalCase> findByInstitutionCodeAndIdempotencyKey(String institutionCode, String idempotencyKey);

    Optional<ExternalCase> findByInstitutionCodeAndComplaintId(String institutionCode, Long complaintId);
}
