package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, Long>, JpaSpecificationExecutor<Complaint> {
    @Modifying
    @Transactional
    @Query("update Complaint c set c.userId = null where c.userId = :userId")
    int clearUserId(@Param("userId") Long userId);

    List<Complaint> findByAddressLatitudeBetweenAndAddressLongitudeBetween(Double minLat, Double maxLat, Double minLng, Double maxLng);
    Page<Complaint> findByUserId(Long userId, Pageable pageable);
    long countByUserId(Long userId);
    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime date);

    @Query("SELECT c.title FROM Complaint c GROUP BY c.title ORDER BY COUNT(c.id) DESC")
    List<String> findPopularTopics(Pageable pageable);
}
