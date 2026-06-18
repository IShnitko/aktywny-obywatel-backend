package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "routing_rules")
@Data
@NoArgsConstructor
public class RoutingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Kategoria zgłoszenia (klucz backendu, np. "road", "lighting"). */
    @Column(nullable = false, unique = true)
    private String category;

    /** Nazwa wydziału, do którego trafia kategoria (odpowiada Department.name). */
    @Column(name = "department_name")
    private String departmentName;

    /** Kanał powiadomienia: "api" lub "email". */
    private String channel;
}
