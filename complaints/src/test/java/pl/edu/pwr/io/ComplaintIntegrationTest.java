package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Integration Tests - Complaint Workflow")
class ComplaintIntegrationTest {

    @Autowired
    private ComplaintRepository complaintRepository;

    @Autowired
    private FileAttachmentRepository fileRepository;

    private AddressData createAddress(String displayName) {
        return new AddressData(
                displayName, 51.1, 17.0, 111L,
                "Street", "1", "Wroclaw", "50-001", "Poland"
        );
    }

    @Test
    @DisplayName("Should create complaint and attach files")
    void testComplaintWithFiles() {
        // Step 1: Create complaint
        Complaint complaint = new Complaint();
        complaint.setTitle("Broken road");
        complaint.setAddress(createAddress("Main St 123"));
        complaint.setCategory("road");
        complaint.setDescription("Large pothole");

        Complaint savedComplaint = complaintRepository.save(complaint);

        // Assert complaint created
        assertNotNull(savedComplaint.getId());
        assertEquals(ComplaintStatus.NEW, savedComplaint.getStatus());
        assertEquals("Broken road", savedComplaint.getTitle());

        // Step 2: Simulate status update
        savedComplaint.setStatus(ComplaintStatus.ROUTED);
        Complaint updatedComplaint = complaintRepository.save(savedComplaint);

        // Assert status updated
        assertEquals(ComplaintStatus.ROUTED, updatedComplaint.getStatus());

        // Step 3: Add attachments
        FileAttachment attachment1 = FileAttachment.create(
                updatedComplaint,
                "photo.jpg",
                "complaint-1/uuid_photo.jpg",
                "image/jpeg",
                3145728L
        );

        FileAttachment attachment2 = FileAttachment.create(
                updatedComplaint,
                "report.pdf",
                "complaint-1/uuid_report.pdf",
                "application/pdf",
                2621440L
        );

        FileAttachment savedFile1 = fileRepository.save(attachment1);
        FileAttachment savedFile2 = fileRepository.save(attachment2);

        // Assert files attached
        assertNotNull(savedFile1.getId());
        assertNotNull(savedFile2.getId());

        // Step 4: Verify everything is linked correctly
        List<FileAttachment> attachments = fileRepository.findByComplaintId(updatedComplaint.getId());
        assertEquals(2, attachments.size());

        Complaint finalComplaint = complaintRepository.findById(updatedComplaint.getId()).orElse(null);
        assertNotNull(finalComplaint);
        assertEquals(ComplaintStatus.ROUTED, finalComplaint.getStatus());
    }

    @Test
    @DisplayName("Should handle multiple complaints with their own attachments")
    void testMultipleComplaintsWithAttachments() {
        // Create 3 complaints
        Complaint complaint1 = createComplaint("Road damage", "Main St", "road");
        Complaint complaint2 = createComplaint("Broken light", "Park", "lighting");
        Complaint complaint3 = createComplaint("Garbage overflow", "Street", "garbage");

        // Add files to complaint1
        addAttachment(complaint1, "photo1.jpg");
        addAttachment(complaint1, "photo2.jpg");

        // Add file to complaint2
        addAttachment(complaint2, "notice.pdf");

        // Add files to complaint3
        addAttachment(complaint3, "report1.pdf");
        addAttachment(complaint3, "report2.pdf");
        addAttachment(complaint3, "report3.pdf");

        // Verify isolation
        List<FileAttachment> files1 = fileRepository.findByComplaintId(complaint1.getId());
        List<FileAttachment> files2 = fileRepository.findByComplaintId(complaint2.getId());
        List<FileAttachment> files3 = fileRepository.findByComplaintId(complaint3.getId());

        assertEquals(2, files1.size());
        assertEquals(1, files2.size());
        assertEquals(3, files3.size());

        // Verify cascading delete
        complaintRepository.delete(complaint1);
        assertEquals(0, fileRepository.findByComplaintId(complaint1.getId()).size());
        assertEquals(1, fileRepository.findByComplaintId(complaint2.getId()).size());
        assertEquals(3, fileRepository.findByComplaintId(complaint3.getId()).size());
    }

    @Test
    @DisplayName("Should retrieve all complaints")
    void testGetAllComplaints() {
        // Create complaints
        createComplaint("Test 1", "Address 1", "road");
        createComplaint("Test 2", "Address 2", "lighting");
        createComplaint("Test 3", "Address 3", "garbage");

        // Retrieve
        List<Complaint> complaints = complaintRepository.findAll();

        // Assert
        assertTrue(complaints.size() >= 3);
    }

    // Helper methods
    private Complaint createComplaint(String title, String addressName, String category) {
        Complaint complaint = new Complaint();
        complaint.setTitle(title);
        complaint.setAddress(createAddress(addressName));
        complaint.setCategory(category);
        complaint.setDescription("Description for " + title);
        return complaintRepository.save(complaint);
    }

    private FileAttachment addAttachment(Complaint complaint, String fileName) {
        FileAttachment attachment = FileAttachment.create(
                complaint,
                fileName,
                "complaint-" + complaint.getId() + "/uuid_" + fileName,
                "application/octet-stream",
                1024L
        );
        complaint.addAttachment(attachment);
        complaintRepository.save(complaint);
        return attachment;
    }
}
