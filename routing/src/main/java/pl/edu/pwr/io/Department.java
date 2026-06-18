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
}
