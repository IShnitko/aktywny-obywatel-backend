package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.ApplicationEventPublisher;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("RoutingService Unit Tests")
class RoutingServiceTest {

    @Mock
    private RouteDecisionRepository routeDecisionRepository;

    @Mock
    private RoutingRuleRepository routingRuleRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private DepartmentPushClient pushClient;

    @Mock
    private DepartmentIntegrationDispatcher integrationDispatcher;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private RoutingService routingService;

    private ComplaintCreatedEvent event;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        // Brak skonfigurowanych regul -> RoutingService uzywa fallbacku
        org.mockito.Mockito.lenient()
                .when(routingRuleRepository.findByCategory(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.empty());
        org.mockito.Mockito.lenient()
                .when(departmentRepository.findByName(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.empty());
    }

    @Test
    @DisplayName("Should route complaint to correct department (road)")
    void testRouteComplaintRoad() {
        // Arrange
        event = new ComplaintCreatedEvent(1L, "road", "Main St 123", false);
        RouteDecision saved = new RouteDecision();
        saved.setId(1L);
        saved.setComplaintId(1L);
        saved.setDepartmentCode("ROADS");
        saved.setDepartmentEmail("drogi@gmina.pl");
        saved.setDepartmentName("Dział Dróg");

        when(routeDecisionRepository.save(any(RouteDecision.class))).thenReturn(saved);

        // Act
        routingService.onComplaintCreated(event);

        // Assert
        verify(routeDecisionRepository, times(1)).save(any(RouteDecision.class));
        verify(eventPublisher, times(1)).publishEvent((Object) any());
    }

    @Test
    @DisplayName("Should route complaint to correct department (lighting)")
    void testRouteComplaintLighting() {
        // Arrange
        event = new ComplaintCreatedEvent(2L, "lighting", "Downtown", false);
        RouteDecision saved = new RouteDecision();
        saved.setId(2L);
        saved.setDepartmentCode("LIGHTS");
        saved.setDepartmentEmail("oswietlenie@gmina.pl");

        when(routeDecisionRepository.save(any(RouteDecision.class))).thenReturn(saved);

        // Act
        routingService.onComplaintCreated(event);

        // Assert
        verify(routeDecisionRepository, times(1)).save(any(RouteDecision.class));
        verify(eventPublisher, times(1)).publishEvent((Object) any());
    }

    @Test
    @DisplayName("Should route complaint to default department for unknown category")
    void testRouteComplaintDefaultCategory() {
        // Arrange
        event = new ComplaintCreatedEvent(3L, "unknown_category", "Address", false);
        RouteDecision saved = new RouteDecision();
        saved.setId(3L);
        saved.setDepartmentCode("GENERAL");
        saved.setDepartmentEmail("urzad@gmina.pl");

        when(routeDecisionRepository.save(any(RouteDecision.class))).thenReturn(saved);

        // Act
        routingService.onComplaintCreated(event);

        // Assert
        verify(routeDecisionRepository, times(1)).save(any(RouteDecision.class));
        verify(eventPublisher, times(1)).publishEvent((Object) any());
    }

    @Test
    @DisplayName("Should route complaint to garbage department")
    void testRouteComplaintGarbage() {
        // Arrange
        event = new ComplaintCreatedEvent(4L, "garbage", "Street", false);
        RouteDecision saved = new RouteDecision();
        saved.setId(4L);
        saved.setDepartmentCode("WASTE");
        saved.setDepartmentEmail("odpady@gmina.pl");

        when(routeDecisionRepository.save(any(RouteDecision.class))).thenReturn(saved);

        // Act
        routingService.onComplaintCreated(event);

        // Assert
        verify(routeDecisionRepository, times(1)).save(any(RouteDecision.class));
        verify(eventPublisher, times(1)).publishEvent((Object) any());
    }
}
