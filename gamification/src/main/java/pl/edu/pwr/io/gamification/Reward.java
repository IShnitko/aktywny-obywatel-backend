package pl.edu.pwr.io.gamification;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Nagroda w sklepie punktów — wymienialna za określoną liczbę punktów. */
@Entity
@Table(name = "rewards")
@Data
@NoArgsConstructor
public class Reward {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String description;

    /** Ikona (emoji) prezentowana na karcie nagrody. */
    private String icon;

    private int costPkt;
    private boolean active;
}
