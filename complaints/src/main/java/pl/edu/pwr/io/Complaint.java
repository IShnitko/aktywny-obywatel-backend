package pl.edu.pwr.io;


import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "complaints")
@Data
@NoArgsConstructor
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    @Embedded
    private AddressData address;

    private String category;
    private String description;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean urgent = false;

    @Enumerated(EnumType.STRING)
    private ComplaintStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private Long userId;

    private String assignedDepartment;

    /** Retencja danych (Faza 4): zgłoszenie RESOLVED po N dniach trafia do archiwum. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean archived = false;

    /** Moment archiwizacji (retencja, Faza 4) — punkt odliczania dla anonimizacji. */
    private LocalDateTime archivedAt;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int viewCount = 0;

    @OneToMany(mappedBy = "complaint", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @org.hibernate.annotations.BatchSize(size = 20)
    private List<FileAttachment> attachments = new ArrayList<>();

    public void addAttachment(FileAttachment attachment) {
        attachments.add(attachment);
        attachment.setComplaint(this);
    }

    public void removeAttachment(FileAttachment attachment) {
        attachments.remove(attachment);
        attachment.setComplaint(null);
    }

    public void incrementViewCount() {
        this.viewCount++;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
        if (this.status == null) {
            this.status = ComplaintStatus.NEW;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
