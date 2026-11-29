package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("ComplaintStatusUpdater Unit Tests")
class ComplaintStatusUpdaterTest {

    @Mock
    private ComplaintRepository complaintRepository;

    @Mock
    private ComplaintHistoryRepository historyRepository;

    @Mock
    private pl.edu.pwr.io.common.AuditService auditService;

    @InjectMocks
    private ComplaintStatusUpdater complaintStatusUpdater;

    private Complaint complaint;
    private ComplaintRoutedEvent event;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        complaint = new Complaint();
        complaint.setId(1L);
        complaint.setTitle("Test");
        complaint.setStatus(ComplaintStatus.NEW);

        event = new ComplaintRoutedEvent(1L, "Dział Dróg", "drogi@gmina.pl", "ROADS");
    }

    @Test
    @DisplayName("Should update complaint status to ROUTED")
    void testOnComplaintRouted() {
        // Arrange
        when(complaintRepository.findById(1L)).thenReturn(Optional.of(complaint));
        when(complaintRepository.save(any(Complaint.class))).thenReturn(complaint);

        // Act
        complaintStatusUpdater.onComplaintRouted(event);

        // Assert
        assertEquals(ComplaintStatus.ROUTED, complaint.getStatus());
        verify(complaintRepository, times(1)).findById(1L);
        verify(complaintRepository, times(1)).save(complaint);
    }

    @Test
    @DisplayName("Should handle when complaint not found")
    void testOnComplaintRoutedNotFound() {
        // Arrange
        when(complaintRepository.findById(999L)).thenReturn(Optional.empty());
        ComplaintRoutedEvent notFoundEvent = new ComplaintRoutedEvent(999L, "Dept", "email@test.pl", "GENERAL");

        // Act
        complaintStatusUpdater.onComplaintRouted(notFoundEvent);

        // Assert
        verify(complaintRepository, times(1)).findById(999L);
        verify(complaintRepository, never()).save(any());
    }
}

