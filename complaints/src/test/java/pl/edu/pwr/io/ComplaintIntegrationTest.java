package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.mock.web.MockMultipartFile;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Integration Tests - Complaint Workflow")
class ComplaintIntegrationTest extends PostgresMinioTestcontainers {

    @Autowired
    private ComplaintRepository complaintRepository;

    @Autowired
    private FileAttachmentRepository fileRepository;

    @Autowired
    private FileUploadService fileUploadService;

    @Autowired
    private MinioClient minioClient;

    @org.junit.jupiter.api.BeforeEach
    void ensureMinioBucket() throws Exception {
        if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket("complaints-attachments").build())) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket("complaints-attachments").build());
        }
    }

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

    @Test
    @DisplayName("Should remove EXIF metadata from uploaded photos")
    void uploadPhotoRemovesExifMetadata() throws Exception {
        Complaint complaint = createComplaint("Photo test", "Main St", "road");
        MockMultipartFile photo = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", jpegWithExifSegment());

        FileAttachmentDto attachment = fileUploadService.uploadAttachment(complaint.getId(), photo);
        byte[] storedPhoto;
        try (var input = fileUploadService.downloadAttachment(attachment.id())) {
            storedPhoto = input.readAllBytes();
        }

        assertNotNull(ImageIO.read(new ByteArrayInputStream(storedPhoto)));
        assertFalse(contains(storedPhoto, new byte[]{'E', 'x', 'i', 'f', 0, 0}));
    }

    private byte[] jpegWithExifSegment() throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", jpeg);
        byte[] original = jpeg.toByteArray();
        byte[] segment = new byte[]{(byte) 0xff, (byte) 0xe1, 0, 10, 'E', 'x', 'i', 'f', 0, 0, 1, 2};
        ByteArrayOutputStream withExif = new ByteArrayOutputStream();
        withExif.write(original, 0, 2);
        withExif.write(segment);
        withExif.write(original, 2, original.length - 2);
        return withExif.toByteArray();
    }

    private boolean contains(byte[] value, byte[] needle) {
        for (int i = 0; i <= value.length - needle.length; i++) {
            boolean match = true;
            for (int j = 0; j < needle.length; j++) {
                if (value[i + j] != needle[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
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
