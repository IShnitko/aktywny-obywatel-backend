package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import pl.edu.pwr.io.common.BusinessException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@DisplayName("ComplaintsService Unit Tests")
class ComplaintsServiceTest {

    @Mock
    private ComplaintRepository complaintRepository;

    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private ComplaintsService complaintService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    @DisplayName("Should create complaint with NEW status")
    void testCreateComplaint() {
        // Arrange
        ComplaintRequestDto request = new ComplaintRequestDto(
                "Broken road",
                "Main St 123",
                "road",
                "Large pothole"
        );

        Complaint savedComplaint = new Complaint();
        savedComplaint.setId(1L);
        savedComplaint.setTitle(request.title());
        savedComplaint.setAddress(request.address());
        savedComplaint.setCategory(request.category());
        savedComplaint.setDescription(request.description());
        savedComplaint.setStatus(ComplaintStatus.NEW);
        savedComplaint.setCreatedAt(LocalDateTime.now());
        savedComplaint.setUpdatedAt(LocalDateTime.now());

        when(complaintRepository.save(any(Complaint.class))).thenReturn(savedComplaint);

        // Act
        ComplaintResponseDto response = complaintService.create(request);

        // Assert
        assertNotNull(response);
        assertEquals(1L, response.id());
        assertEquals(ComplaintStatus.NEW, response.status());
        assertEquals(request.title(), response.title());
        assertEquals(request.address(), response.address());
        assertEquals(request.category(), response.category());
        assertEquals(request.description(), response.description());
        verify(complaintRepository, times(1)).save(any(Complaint.class));
        verify(eventPublisher, times(1)).publishEvent(any());
    }

    @Test
    @DisplayName("Should retrieve complaint by ID")
    void testGetComplaintById() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setId(1L);
        complaint.setTitle("Test");
        complaint.setAddress("123 Main");
        complaint.setCategory("road");
        complaint.setDescription("Test description");
        complaint.setStatus(ComplaintStatus.ROUTED);
        complaint.setCreatedAt(LocalDateTime.now());
        complaint.setUpdatedAt(LocalDateTime.now());

        when(complaintRepository.findById(1L)).thenReturn(Optional.of(complaint));

        // Act
        ComplaintResponseDto response = complaintService.getById(1L);

        // Assert
        assertNotNull(response);
        assertEquals(1L, response.id());
        assertEquals("Test", response.title());
        assertEquals(ComplaintStatus.ROUTED, response.status());
        verify(complaintRepository, times(1)).findById(1L);
    }

    @Test
    @DisplayName("Should throw exception when complaint not found")
    void testGetComplaintByIdNotFound() {
        // Arrange
        when(complaintRepository.findById(999L)).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(BusinessException.class, () -> complaintService.getById(999L));
        verify(complaintRepository, times(1)).findById(999L);
    }

    @Test
    @DisplayName("Should get all complaints")
    void testGetAllComplaints() {
        // Arrange
        Complaint complaint1 = new Complaint();
        complaint1.setId(1L);
        complaint1.setTitle("Test 1");
        complaint1.setStatus(ComplaintStatus.NEW);
        complaint1.setCreatedAt(LocalDateTime.now());
        complaint1.setUpdatedAt(LocalDateTime.now());

        Complaint complaint2 = new Complaint();
        complaint2.setId(2L);
        complaint2.setTitle("Test 2");
        complaint2.setStatus(ComplaintStatus.ROUTED);
        complaint2.setCreatedAt(LocalDateTime.now());
        complaint2.setUpdatedAt(LocalDateTime.now());

        when(complaintRepository.findAll()).thenReturn(java.util.List.of(complaint1, complaint2));

        // Act
        java.util.List<ComplaintResponseDto> responses = complaintService.getAll();

        // Assert
        assertNotNull(responses);
        assertEquals(2, responses.size());
        assertEquals(1L, responses.get(0).id());
        assertEquals(2L, responses.get(1).id());
        verify(complaintRepository, times(1)).findAll();
    }

    @Test
    @DisplayName("Should return empty list when no complaints exist")
    void testGetAllComplaintsEmpty() {
        // Arrange
        when(complaintRepository.findAll()).thenReturn(java.util.List.of());

        // Act
        java.util.List<ComplaintResponseDto> responses = complaintService.getAll();

        // Assert
        assertNotNull(responses);
        assertTrue(responses.isEmpty());
        verify(complaintRepository, times(1)).findAll();
    }
}

