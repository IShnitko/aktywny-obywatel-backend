package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ComplaintHistoryRepository extends JpaRepository<ComplaintHistory, Long> {
    List<ComplaintHistory> findByComplaintIdOrderByCreatedAtDesc(Long complaintId);

    /** Ostatni wpis RESOLVED – używany do przywrócenia statusu po odrzuceniu raportu (WF-69). */
    Optional<ComplaintHistory> findTopByComplaintIdAndNewStatusOrderByCreatedAtDesc(
            Long complaintId, ComplaintStatus newStatus);
}
