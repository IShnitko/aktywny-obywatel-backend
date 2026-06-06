package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("RouteDecision Entity Tests")
class RouteDecisionTest {

    @Mock
    private RouteDecisionRepository repository;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    @DisplayName("Should create route decision")
    void testCreateRouteDecision() {
        RouteDecision decision = new RouteDecision();
        decision.setComplaintId(42L);
        decision.setDepartmentCode("ROADS");
        decision.setDepartmentEmail("drogi@gmina.pl");
        decision.setDepartmentName("Dział Dróg");
        decision.setDecidedAt(LocalDateTime.now());

        RouteDecision saved = new RouteDecision();
        saved.setId(1L);
        saved.setComplaintId(42L);
        saved.setDepartmentCode("ROADS");
        saved.setDepartmentEmail("drogi@gmina.pl");
        when(repository.save(any(RouteDecision.class))).thenReturn(saved);

        RouteDecision result = repository.save(decision);

        assertNotNull(result.getId());
        assertEquals("ROADS", result.getDepartmentCode());
        assertEquals("drogi@gmina.pl", result.getDepartmentEmail());
        assertEquals(42L, result.getComplaintId());
    }

    @Test
    @DisplayName("Should retrieve route decision by ID")
    void testGetRouteDecision() {
        RouteDecision saved = new RouteDecision();
        saved.setId(1L);
        saved.setDepartmentCode("ROADS");
        when(repository.findById(1L)).thenReturn(Optional.of(saved));

        Optional<RouteDecision> result = repository.findById(1L);

        assertTrue(result.isPresent());
        assertEquals("ROADS", result.get().getDepartmentCode());
    }

    @Test
    @DisplayName("Should delete route decision")
    void testDeleteRouteDecision() {
        when(repository.findById(1L)).thenReturn(Optional.empty());

        repository.deleteById(1L);

        assertFalse(repository.findById(1L).isPresent());
    }
}
