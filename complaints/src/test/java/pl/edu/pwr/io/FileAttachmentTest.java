package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("FileAttachment Entity Tests")
class FileAttachmentTest extends PostgresMinioTestcontainers {

    @Autowired
    private FileAttachmentRepository repository;

    @Autowired
    private ComplaintRepository complaintRepository;

    @Test
    @DisplayName("Should create file attachment linked to complaint")
    void testCreateFileAttachment() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(new AddressData("123 Main", 51.1, 17.0, 111L, "Main", "123", "Wroclaw", "50-001", "Poland"));
        complaint.setCategory("road");
        Complaint saved = complaintRepository.save(complaint);

        FileAttachment attachment = FileAttachment.create(
                saved,
                "test.pdf",
                "complaint-1/uuid_test.pdf",
                "application/pdf",
                2048L
        );

        // Act
        FileAttachment savedAttachment = repository.save(attachment);

        // Assert
        assertNotNull(savedAttachment.getId());
        assertEquals("test.pdf", savedAttachment.getFileName());
        assertEquals(saved.getId(), savedAttachment.getComplaint().getId());
        assertNotNull(savedAttachment.getUploadedAt());
    }

    @Test
    @DisplayName("Should retrieve attachments for complaint")
    void testGetAttachmentsByComplaint() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(new AddressData("123 Main", 51.1, 17.0, 111L, "Main", "123", "Wroclaw", "50-001", "Poland"));
        complaint.setCategory("road");
        Complaint saved = complaintRepository.save(complaint);

        FileAttachment attachment1 = FileAttachment.create(saved, "file1.pdf", "path1", "pdf", 1024L);
        FileAttachment attachment2 = FileAttachment.create(saved, "file2.jpg", "path2", "jpg", 2048L);

        repository.save(attachment1);
        repository.save(attachment2);

        // Act
        var attachments = repository.findByComplaintId(saved.getId());

        // Assert
        assertEquals(2, attachments.size());
        assertTrue(attachments.stream().anyMatch(a -> a.getFileName().equals("file1.pdf")));
        assertTrue(attachments.stream().anyMatch(a -> a.getFileName().equals("file2.jpg")));
    }

    @Test
    @DisplayName("Should delete attachment when complaint is deleted")
    void testCascadingDelete() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(new AddressData("123 Main", 51.1, 17.0, 111L, "Main", "123", "Wroclaw", "50-001", "Poland"));
        complaint.setCategory("road");
        Complaint saved = complaintRepository.save(complaint);

        FileAttachment attachment = FileAttachment.create(saved, "test.pdf", "path", "pdf", 1024L);
        saved.addAttachment(attachment);
        saved = complaintRepository.save(saved);
        Long attachmentId = saved.getAttachments().get(0).getId();

        // Act
        complaintRepository.delete(saved);

        // Assert
        assertFalse(repository.findById(attachmentId).isPresent());
    }

    @Test
    @DisplayName("Should delete single attachment")
    void testDeleteAttachment() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(new AddressData("123 Main", 51.1, 17.0, 111L, "Main", "123", "Wroclaw", "50-001", "Poland"));
        complaint.setCategory("road");
        Complaint saved = complaintRepository.save(complaint);

        FileAttachment attachment = FileAttachment.create(saved, "test.pdf", "path", "pdf", 1024L);
        saved.addAttachment(attachment);
        saved = complaintRepository.save(saved);
        Long attachmentId = saved.getAttachments().get(0).getId();

        // Act
        repository.deleteById(attachmentId);

        // Assert
        assertFalse(repository.findById(attachmentId).isPresent());
    }
}
