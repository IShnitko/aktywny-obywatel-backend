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

    @Column(name = "integration_type", nullable = false)
    private String integrationType = "REST_PUSH";

    @Column(name = "oauth_token_url")
    private String oauthTokenUrl;

    @Column(name = "oauth_client_id")
    private String oauthClientId;

    @Column(name = "oauth_secret_reference")
    private String oauthSecretReference;

    @Column(name = "oauth_scope")
    private String oauthScope;

    @Column(name = "open311_service_code")
    private String open311ServiceCode;
}
