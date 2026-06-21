package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.Query;

public interface ComplaintRepository extends JpaRepository<Complaint, Long> {
    List<Complaint> findByAddressLatitudeBetweenAndAddressLongitudeBetween(Double minLat, Double maxLat, Double minLng, Double maxLng);
    Page<Complaint> findByUserId(Long userId, Pageable pageable);

    @Query("SELECT c.title FROM Complaint c GROUP BY c.title ORDER BY COUNT(c.id) DESC")
    List<String> findPopularTopics(Pageable pageable);
}
