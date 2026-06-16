package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ComplaintRepository extends JpaRepository<Complaint, Long> {
    List<Complaint> findByAddressLatitudeBetweenAndAddressLongitudeBetween(Double minLat, Double maxLat, Double minLng, Double maxLng);
    Page<Complaint> findByUserId(Long userId, Pageable pageable);
}
