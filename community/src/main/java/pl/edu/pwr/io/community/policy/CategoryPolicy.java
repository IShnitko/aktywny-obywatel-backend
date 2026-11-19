package pl.edu.pwr.io.community.policy;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import pl.edu.pwr.io.community.SelfOrganizationLevel;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Polityka samoorganizacji dla kategorii zgłoszeń (tabela community_category_policy).
 */
@Entity
@Table(name = "community_category_policy")
@Data
@NoArgsConstructor
public class CategoryPolicy {

    @Id
    private String categoryCode;

    @Enumerated(EnumType.STRING)
    private SelfOrganizationLevel level;

    private Long updatedBy;
    private LocalDateTime updatedAt;

    public CategoryPolicy(String categoryCode, SelfOrganizationLevel level) {
        this.categoryCode = categoryCode;
        this.level = level;
    }

    @jakarta.persistence.PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
