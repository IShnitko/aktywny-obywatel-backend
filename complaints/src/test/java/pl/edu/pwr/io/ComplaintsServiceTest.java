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
    private ComplaintHistoryRepository historyRepository;

    @Mock
    private UrgentVoteRepository urgentVoteRepository;

    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Mock
    private pl.edu.pwr.io.common.AuditService auditService;

    @InjectMocks
    private ComplaintsService complaintService;

    private AddressDto testAddressDto;
    private AddressData testAddressData;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        testAddressDto = new AddressDto(
                "Main St 123, Wroclaw, Poland",
                51.1079, 17.0385, 12345L,
                "Main St", "123", "Wroclaw", "50-001", "Poland"
        );
        testAddressData = new AddressData(
                "Main St 123, Wroclaw, Poland",
                51.1079, 17.0385, 12345L,
                "Main St", "123", "Wroclaw", "50-001", "Poland"
        );
        when(historyRepository.findByComplaintIdOrderByCreatedAtDesc(anyLong())).thenReturn(java.util.List.of());
    }

    @Test
    @DisplayName("Should create complaint with NEW status")
    void testCreateComplaint() {
        // Arrange
        ComplaintRequestDto request = new ComplaintRequestDto(
                "Broken road",
                testAddressDto,
                "road",
                "Large pothole",
                false,
                1L
        );

        Complaint savedComplaint = new Complaint();
        savedComplaint.setId(1L);
        savedComplaint.setTitle(request.title());
        savedComplaint.setAddress(testAddressData);
        savedComplaint.setCategory(request.category());
        savedComplaint.setDescription(request.description());
        savedComplaint.setStatus(ComplaintStatus.NEW);
        savedComplaint.setCreatedAt(LocalDateTime.now());
        savedComplaint.setUpdatedAt(LocalDateTime.now());
        savedComplaint.setUserId(1L);

        when(complaintRepository.save(any(Complaint.class))).thenReturn(savedComplaint);

        // Act
        ComplaintResponseDto response = complaintService.create(request);

        // Assert
        assertNotNull(response);
        assertEquals(1L, response.id());
        assertEquals(ComplaintStatus.NEW, response.status());
        assertEquals(request.title(), response.title());
        assertNotNull(response.address());
        assertEquals(testAddressDto.displayName(), response.address().displayName());
        assertEquals(request.category(), response.category());
        assertEquals(request.description(), response.description());
        assertEquals(1L, response.userId());
        verify(complaintRepository, times(1)).save(any(Complaint.class));
        verify(eventPublisher, times(1)).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("Should throw exception when address is null")
    void testCreateComplaintWithoutAddress() {
        // Arrange
        ComplaintRequestDto request = new ComplaintRequestDto(
                "Broken road", null, "road", "Large pothole", false, 1L
        );

        // Act & Assert
        assertThrows(BusinessException.class, () -> complaintService.create(request));
        verify(complaintRepository, never()).save(any(Complaint.class));
    }

    @Test
    @DisplayName("Should retrieve complaint by ID")
    void testGetComplaintById() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setId(1L);
        complaint.setTitle("Test");
        complaint.setAddress(testAddressData);
        complaint.setCategory("road");
        complaint.setDescription("Test description");
        complaint.setStatus(ComplaintStatus.ROUTED);
        complaint.setCreatedAt(LocalDateTime.now());
        complaint.setUpdatedAt(LocalDateTime.now());
        complaint.setUserId(1L);

        when(complaintRepository.findById(1L)).thenReturn(Optional.of(complaint));

        // Act
        ComplaintResponseDto response = complaintService.getById(1L);

        // Assert
        assertNotNull(response);
        assertEquals(1L, response.id());
        assertEquals("Test", response.title());
        assertEquals(ComplaintStatus.ROUTED, response.status());
        assertNotNull(response.address());
        assertEquals("Main St 123, Wroclaw, Poland", response.address().displayName());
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

        org.springframework.data.domain.Page<Complaint> page = new org.springframework.data.domain.PageImpl<>(java.util.List.of(complaint1, complaint2));
        when(complaintRepository.findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class), org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class))).thenReturn(page);

        // Act
        PagedResponseDto<ComplaintResponseDto> responses = complaintService.getAll(null, null, org.springframework.data.domain.PageRequest.of(0, 20));

        // Assert
        assertNotNull(responses);
        assertEquals(2, responses.content().size());
        assertEquals(1L, responses.content().get(0).id());
        assertEquals(2L, responses.content().get(1).id());
        verify(complaintRepository, times(1)).findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class), org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class));
    }

    @Test
    @DisplayName("Should return empty list when no complaints exist")
    void testGetAllComplaintsEmpty() {
        // Arrange
        org.springframework.data.domain.Page<Complaint> page = new org.springframework.data.domain.PageImpl<>(java.util.List.of());
        when(complaintRepository.findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class), org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class))).thenReturn(page);

        // Act
        PagedResponseDto<ComplaintResponseDto> responses = complaintService.getAll(null, null, org.springframework.data.domain.PageRequest.of(0, 20));

        // Assert
        assertNotNull(responses);
        assertTrue(responses.content().isEmpty());
        verify(complaintRepository, times(1)).findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class), org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class));
    }
}
