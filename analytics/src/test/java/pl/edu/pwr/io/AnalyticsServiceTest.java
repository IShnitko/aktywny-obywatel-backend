package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("AnalyticsService Unit Tests")
class AnalyticsServiceTest {

    @Mock
    private AnalyticsStatRepository analyticsRepository;

    @InjectMocks
    private AnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    @DisplayName("Should increment total complaints on complaint created")
    void testOnComplaintCreated() {
        // Arrange
        ComplaintCreatedEvent event = new ComplaintCreatedEvent(1L, null, "road", "Main St 123", false);
        AnalyticsStat stat = AnalyticsStat.init("road");
        stat.setId(1L);

        when(analyticsRepository.findByCategory("road")).thenReturn(Optional.of(stat));
        when(analyticsRepository.save(any(AnalyticsStat.class))).thenReturn(stat);

        // Act
        analyticsService.onComplaintCreated(event);

        // Assert
        assertEquals(1L, stat.getTotalComplaints());
        verify(analyticsRepository, times(1)).findByCategory("road");
        verify(analyticsRepository, times(1)).save(stat);
    }

    @Test
    @DisplayName("Should create new stat entry if category not found")
    void testOnComplaintCreatedNewCategory() {
        // Arrange
        ComplaintCreatedEvent event = new ComplaintCreatedEvent(1L, null, "water", "Address", false);

        when(analyticsRepository.findByCategory("water")).thenReturn(Optional.empty());
        
        AnalyticsStat newStat = AnalyticsStat.init("water");
        newStat.setId(1L);
        
        when(analyticsRepository.save(any(AnalyticsStat.class))).thenReturn(newStat);

        // Act
        analyticsService.onComplaintCreated(event);

        // Assert
        verify(analyticsRepository, times(1)).findByCategory("water");
        verify(analyticsRepository, times(2)).save(any(AnalyticsStat.class));
    }

    @Test
    @DisplayName("Should increment total routed on complaint routed")
    void testOnComplaintRouted() {
        // Arrange
        ComplaintRoutedEvent event = new ComplaintRoutedEvent(1L, "Dział Dróg", "drogi@gmina.pl", "ROADS");
        
        AnalyticsStat stat1 = AnalyticsStat.init("road");
        stat1.setId(1L);
        AnalyticsStat stat2 = AnalyticsStat.init("lighting");
        stat2.setId(2L);

        when(analyticsRepository.findAll()).thenReturn(List.of(stat1, stat2));
        when(analyticsRepository.save(any(AnalyticsStat.class))).thenReturn(new AnalyticsStat());

        // Act
        analyticsService.onComplaintRouted(event);

        // Assert
        assertEquals(1L, stat1.getTotalRouted());
        assertEquals(1L, stat2.getTotalRouted());
        verify(analyticsRepository, times(1)).findAll();
        verify(analyticsRepository, times(2)).save(any(AnalyticsStat.class));
    }

    @Test
    @DisplayName("Should get all statistics")
    void testGetAll() {
        // Arrange
        AnalyticsStat stat1 = AnalyticsStat.init("road");
        stat1.setId(1L);
        stat1.setTotalComplaints(5L);
        stat1.setTotalRouted(4L);

        AnalyticsStat stat2 = AnalyticsStat.init("lighting");
        stat2.setId(2L);
        stat2.setTotalComplaints(3L);
        stat2.setTotalRouted(3L);

        when(analyticsRepository.findAll()).thenReturn(List.of(stat1, stat2));

        // Act
        List<AnalyticsStatDto> results = analyticsService.getAll();

        // Assert
        assertNotNull(results);
        assertEquals(2, results.size());
        assertEquals("road", results.get(0).category());
        assertEquals(5L, results.get(0).totalComplaints());
        verify(analyticsRepository, times(1)).findAll();
    }

    @Test
    @DisplayName("Should get statistics by category")
    void testGetByCategory() {
        // Arrange
        AnalyticsStat stat = AnalyticsStat.init("road");
        stat.setId(1L);
        stat.setTotalComplaints(5L);
        stat.setTotalRouted(4L);

        when(analyticsRepository.findByCategory("road")).thenReturn(Optional.of(stat));

        // Act
        AnalyticsStatDto result = analyticsService.getByCategory("road");

        // Assert
        assertNotNull(result);
        assertEquals("road", result.category());
        assertEquals(5L, result.totalComplaints());
        assertEquals(4L, result.totalRouted());
        verify(analyticsRepository, times(1)).findByCategory("road");
    }

    @Test
    @DisplayName("Should throw exception when category not found")
    void testGetByCategoryNotFound() {
        // Arrange
        when(analyticsRepository.findByCategory("unknown")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(RuntimeException.class, () -> analyticsService.getByCategory("unknown"));
        verify(analyticsRepository, times(1)).findByCategory("unknown");
    }
}

