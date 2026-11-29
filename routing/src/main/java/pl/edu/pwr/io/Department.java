package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "departments")
@Data
@NoArgsConstructor
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    private String email;

    @Column(name = "api_url")
    private String apiUrl;

    /** Hash (BCrypt) klucza API urzędu do zmiany statusu. Sam klucz nie jest przechowywany. */
    @Column(name = "api_key_hash")
    private String apiKeyHash;

    /**
     * Szyfrowane dane uwierzytelniające WYCHODZĄCE instytucji (Faza 2) –
     * AES-256-GCM, format v{n}:{iv}:{ciphertext}. Nigdy nie wraca do DTO/logów.
     */
    @Column(name = "outbound_credentials_enc")
    private String outboundCredentialsEnc;
}
