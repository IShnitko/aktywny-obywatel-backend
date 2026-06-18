package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "categories")
@Data
@NoArgsConstructor
public class Category {

    @Id
    @Column(name = "code")
    private String code;          // np. "roads" (id w API)

    private String label;
    private String color;
    private String email;

    @Column(name = "disclaimer", length = 1000)
    private String disclaimer;

    private Integer sortOrder;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "category_topics", joinColumns = @JoinColumn(name = "category_code"))
    @OrderColumn(name = "position")
    @Column(name = "topic", length = 500)
    private List<String> topics = new ArrayList<>();
}
