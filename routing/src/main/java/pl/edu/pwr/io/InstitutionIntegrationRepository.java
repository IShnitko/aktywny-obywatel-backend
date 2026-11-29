package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InstitutionIntegrationRepository extends JpaRepository<InstitutionIntegration, Long> {

    Optional<InstitutionIntegration> findByDepartmentId(Long departmentId);

    List<InstitutionIntegration> findByAdapterTypeAndPollEnabledTrue(String adapterType);
}
