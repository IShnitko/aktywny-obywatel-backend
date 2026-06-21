package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import pl.edu.pwr.io.common.BusinessException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("FileUploadService Unit Tests")
class FileUploadServiceTest {

    @Mock
    private FileAttachmentRepository fileRepository;

    @Mock
    private ComplaintRepository complaintRepository;

    @Mock
    private io.minio.MinioClient minioClient;

    private FileUploadService fileUploadService;
    private Complaint complaint;
    private MultipartFile testFile;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        fileUploadService = new FileUploadService(minioClient, fileRepository, complaintRepository);

        ReflectionTestUtils.setField(fileUploadService, "bucket", "test-bucket");

        complaint = new Complaint();
        complaint.setId(1L);
        complaint.setTitle("Test");
        complaint.setStatus(ComplaintStatus.NEW);

        testFile = new MockMultipartFile(
                "file",
                "test.pdf",
                "application/pdf",
                "test content".getBytes()
        );
    }

    @Test
    @DisplayName("Should get attachments by complaint ID")
    void testGetAttachmentsByComplaint() {
        // Arrange
        FileAttachment attachment1 = new FileAttachment();
        attachment1.setId(1L);
        attachment1.setFileName("file1.pdf");
        attachment1.setMinioPath("complaint-1/uuid_file1.pdf");
        attachment1.setUploadedAt(java.time.LocalDateTime.now());

        FileAttachment attachment2 = new FileAttachment();
        attachment2.setId(2L);
        attachment2.setFileName("file2.jpg");
        attachment2.setMinioPath("complaint-1/uuid_file2.jpg");
        attachment2.setUploadedAt(java.time.LocalDateTime.now());

        when(fileRepository.findByComplaintId(1L)).thenReturn(List.of(attachment1, attachment2));

        // Act
        List<FileAttachmentDto> results = fileUploadService.getAttachmentsByComplaint(1L);

        // Assert
        assertNotNull(results);
        assertEquals(2, results.size());
        assertEquals("file1.pdf", results.get(0).fileName());
        assertEquals("file2.jpg", results.get(1).fileName());
        verify(fileRepository, times(1)).findByComplaintId(1L);
    }

    @Test
    @DisplayName("Should return empty list when no attachments found")
    void testGetAttachmentsByComplaintEmpty() {
        // Arrange
        when(fileRepository.findByComplaintId(1L)).thenReturn(List.of());

        // Act
        List<FileAttachmentDto> results = fileUploadService.getAttachmentsByComplaint(1L);

        // Assert
        assertNotNull(results);
        assertTrue(results.isEmpty());
        verify(fileRepository, times(1)).findByComplaintId(1L);
    }
}
