package pl.edu.pwr.io.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.edu.pwr.io.AnalyticsService;
import pl.edu.pwr.io.AnalyticsStatDto;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AnalyticsController.class)
@org.springframework.test.context.ActiveProfiles("test")
@DisplayName("AnalyticsController Integration Tests")
class AnalyticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnalyticsService analyticsService;

    @MockitoBean
    private pl.edu.pwr.io.RoutingAdminService routingAdminService;

    private AnalyticsStatDto statDto;

    @BeforeEach
    void setUp() {
        statDto = new AnalyticsStatDto("road", 5L, 4L);
    }

    @Test
    @DisplayName("Should get all analytics statistics")
    void testGetAll() throws Exception {
        // Arrange
        List<AnalyticsStatDto> stats = List.of(
                new AnalyticsStatDto("road", 5L, 4L),
                new AnalyticsStatDto("lighting", 3L, 3L),
                new AnalyticsStatDto("garbage", 2L, 2L)
        );
        when(analyticsService.getAll()).thenReturn(stats);

        // Act & Assert
        mockMvc.perform(get("/api/analytics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].category").value("road"))
                .andExpect(jsonPath("$.data[0].totalComplaints").value(5))
                .andExpect(jsonPath("$.data[1].category").value("lighting"));

        verify(analyticsService, times(1)).getAll();
    }

    @Test
    @DisplayName("Should get analytics by category")
    void testGetByCategory() throws Exception {
        // Arrange
        when(analyticsService.getByCategory("road")).thenReturn(statDto);

        // Act & Assert
        mockMvc.perform(get("/api/analytics/road"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$[0].category").value("road"))
                .andExpect(jsonPath("$[0].totalComplaints").value(10))
                .andExpect(jsonPath("$[0].totalRouted").value(5));

        verify(analyticsService, times(1)).getByCategory("road");
    }
}
