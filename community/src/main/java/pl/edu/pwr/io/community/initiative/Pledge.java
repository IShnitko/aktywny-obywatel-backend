package pl.edu.pwr.io.community.initiative;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Deklaracja uczestnika: co i ile przyniesie (WF-63).
 * Unikalność (resource_id, user_id) – jedna deklaracja na zasób.
 */
@Entity
@Table(name = "community_pledge",
        uniqueConstraints = @UniqueConstraint(columnNames = {"resource_id", "user_id"}))
@Data
@NoArgsConstructor
public class Pledge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long resourceId;
    private Long userId;
    private int quantity;

    public Pledge(Long resourceId, Long userId, int quantity) {
        this.resourceId = resourceId;
        this.userId = userId;
        this.quantity = quantity;
    }
}
