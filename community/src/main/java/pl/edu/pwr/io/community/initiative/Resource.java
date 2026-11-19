package pl.edu.pwr.io.community.initiative;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Potrzebny zasób (np. worki, rękawice) z liczbą sztuk (WF-63).
 */
@Entity
@Table(name = "community_resource")
@Data
@NoArgsConstructor
public class Resource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long initiativeId;
    private String name;
    private int quantity;

    public Resource(Long initiativeId, String name, int quantity) {
        this.initiativeId = initiativeId;
        this.name = name;
        this.quantity = quantity;
    }
}
