package pl.edu.pwr.io.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumberHash(String phoneNumber);

    /** Konto powiązane z zewnętrzną tożsamością OIDC (sub providera) – Faza 2. */
    Optional<User> findByOidcSubject(String oidcSubject);
}