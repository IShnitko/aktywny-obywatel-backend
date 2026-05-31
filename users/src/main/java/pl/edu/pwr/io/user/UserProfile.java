package pl.edu.pwr.io.user;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_profiles")
@Data
@NoArgsConstructor
public class UserProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String salt;
    private String iv;

    private int numberOfIterations;
    private String algorithm;

    private byte[] encryptedData;
}