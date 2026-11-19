package pl.edu.pwr.io.community.consultation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ConsultationRepository extends JpaRepository<Consultation, Long> {

    Optional<Consultation> findByComplaintId(Long complaintId);

    /** Konsultacje do zamknięcia przez zadanie okresowe (WF-37). */
    List<Consultation> findByStatusAndClosesAtBefore(ConsultationStatus status, LocalDateTime moment);

    List<Consultation> findByStatus(ConsultationStatus status);
}
