package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByInstitutionCodeAndIdempotencyKey(String institutionCode, String idempotencyKey);

    List<Delivery> findByComplaintIdOrderByCreatedAtDesc(Long complaintId);

    List<Delivery> findByInstitutionNameOrderByCreatedAtDesc(String institutionName);

    List<Delivery> findTop100ByOrderByCreatedAtDesc();

    /** Kolejka pollingu statusów zewnętrznych (Open311): doręczone z referencją. */
    List<Delivery> findByChannelAndStatusAndExternalRefIsNotNull(String channel, String status);
}
