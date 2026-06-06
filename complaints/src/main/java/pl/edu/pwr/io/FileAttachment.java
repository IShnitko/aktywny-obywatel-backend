package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "file_attachments")
@Data
@NoArgsConstructor
public class FileAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "complaint_id", nullable = false)
    private Complaint complaint;

    private String fileName;
    private String minioPath;
    private String contentType;
    private Long fileSize;
    private LocalDateTime uploadedAt;

    @PrePersist
    void onCreate() {
        this.uploadedAt = LocalDateTime.now();
    }

    public static FileAttachment create(Complaint complaint, String fileName, String minioPath, String contentType, Long fileSize) {
        FileAttachment attachment = new FileAttachment();
        attachment.complaint = complaint;
        attachment.fileName = fileName;
        attachment.minioPath = minioPath;
        attachment.contentType = contentType;
        attachment.fileSize = fileSize;
        return attachment;
    }
}

