package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {

    List<DeliveryAttempt> findByDeliveryIdOrderByAttemptNoAsc(Long deliveryId);

    List<DeliveryAttempt> findTop200ByOrderByAttemptedAtDesc();
}
