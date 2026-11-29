package pl.edu.pwr.io.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Dostęp do tokenów odświeżania (rotacja + odwołania). */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByTokenFamily(UUID tokenFamily);

    List<RefreshToken> findByUserId(Long userId);

    void deleteByUserId(Long userId);
}
