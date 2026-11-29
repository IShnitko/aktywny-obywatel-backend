package pl.edu.pwr.io.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserConsentRepository extends JpaRepository<UserConsent, Long> {

    List<UserConsent> findByUserIdOrderByAcceptedAtDesc(Long userId);

    boolean existsByUserIdAndConsentTypeAndDocumentVersion(
            Long userId, String consentType, String documentVersion);
}
