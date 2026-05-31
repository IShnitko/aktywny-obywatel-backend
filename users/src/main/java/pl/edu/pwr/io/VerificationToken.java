package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import pl.edu.pwr.io.user.User;

import java.time.Instant;

@Entity
@Table(name = "verification_token")
@Data
@NoArgsConstructor
public class VerificationToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String token;
    private Instant expiresAt;

    @OneToOne(targetEntity = User.class, fetch = FetchType.EAGER)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;
}