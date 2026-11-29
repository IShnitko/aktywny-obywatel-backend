package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, Long>, JpaSpecificationExecutor<Complaint> {
    List<Complaint> findByAddressLatitudeBetweenAndAddressLongitudeBetween(Double minLat, Double maxLat, Double minLng, Double maxLng);
    Page<Complaint> findByUserId(Long userId, Pageable pageable);
    List<Complaint> findByUserId(Long userId);
    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime date);

    /** Retencja (Faza 4): RESOLVED niearchiwizowane, ostatnia zmiana starsza niż próg. */
    List<Complaint> findByStatusAndArchivedFalseAndUpdatedAtBefore(ComplaintStatus status, LocalDateTime before);

    /** Retencja (Faza 4): zarchiwizowane przed progiem anonimizacji/usunięcia. */
    List<Complaint> findByArchivedTrueAndArchivedAtBefore(LocalDateTime before);

    @Query("SELECT c.title FROM Complaint c GROUP BY c.title ORDER BY COUNT(c.id) DESC")
    List<String> findPopularTopics(Pageable pageable);
}
