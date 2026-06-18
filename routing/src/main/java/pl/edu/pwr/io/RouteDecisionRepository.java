package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RouteDecisionRepository extends JpaRepository<RouteDecision, Long> {

    // wszystkie decyzje skierowane do danego urzędu (po kodzie działu)
    List<RouteDecision> findByDepartmentCode(String departmentCode);

    Optional<RouteDecision> findByComplaintId(Long complaintId);
}
