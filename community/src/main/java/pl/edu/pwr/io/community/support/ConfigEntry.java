package pl.edu.pwr.io.community.support;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Nadpisanie pojedynczego parametru modułu (tabela community_config). */
@Entity
@Table(name = "community_config")
@Data
@NoArgsConstructor
public class ConfigEntry {

    @Id
    @jakarta.persistence.Column(name = "param_key")
    private String key;

    @jakarta.persistence.Column(name = "param_value")
    private String value;

    public ConfigEntry(String key, String value) {
        this.key = key;
        this.value = value;
    }
}
