package pl.edu.pwr.io.controller.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditLog;
import pl.edu.pwr.io.common.AuditLogRepository;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.controller.CurrentUserResolver;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Panel audytu (Faza 4): filtry, stronicowanie i eksport CSV — sam eksport
 * jest rejestrowany w dzienniku (AUDIT_LOG_EXPORTED).
 */
@WebMvcTest(AdminAuditController.class)
@ActiveProfiles("test")
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc(addFilters = false)
@DisplayName("AdminAuditController – przegląd i eksport dziennika audytu (Faza 4)")
class AdminAuditControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuditLogRepository auditLogRepository;

    @MockitoBean
    private AuditService auditService;

    @MockitoBean
    private CurrentUserResolver currentUser;

    @MockitoBean
    private pl.edu.pwr.io.RoutingAdminService routingAdminService;

    private AuditLog entry;

    @BeforeEach
    void setUp() {
        entry = AuditLog.of(AuditAction.USER_BLOCKED, 1L, "ADMIN", "USER", "42",
                "{\"sessionsRevoked\":true}", "ip-hash-1");
        entry.setId(100L);
        when(currentUser.currentUserIdOrNull()).thenReturn(1L);
    }

    @Test
    @DisplayName("Zwraca stronicowane wpisy dziennika z filtrami")
    void listsEntries() throws Exception {
        when(auditLogRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class),
                any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(entry), PageRequest.of(0, 25), 1));

        mockMvc.perform(get("/api/admin/audit")
                        .param("action", "USER_BLOCKED")
                        .param("actorId", "1")
                        .param("targetType", "USER")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("USER_BLOCKED"))
                .andExpect(jsonPath("$.content[0].actorRole").value("ADMIN"))
                .andExpect(jsonPath("$.content[0].targetId").value("42"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("Nieznane działanie audytu → 400")
    void unknownActionIsRejected() throws Exception {
        mockMvc.perform(get("/api/admin/audit").param("action", "NOT_AN_ACTION"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Eksport CSV z nagłówkiem i wpisem audytu o samym eksportcie")
    void exportsCsvAndAuditsTheExport() throws Exception {
        when(auditLogRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class),
                any(Sort.class)))
                .thenReturn(List.of(entry));

        mockMvc.perform(get("/api/admin/audit/export").param("action", "USER_BLOCKED"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().contentTypeCompatibleWith("text/csv"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(org.hamcrest.Matchers.containsString("Dzialanie")));

        verify(auditService).record(eq(AuditAction.AUDIT_LOG_EXPORTED), eq(1L), eq("ADMIN"),
                eq("AUDIT_LOG"), any(), any());
    }

    @Test
    @DisplayName("Eksport ignoruje nieprawidłową datę → 400")
    void invalidDateIsRejected() throws Exception {
        mockMvc.perform(get("/api/admin/audit/export").param("from", "31/12/2026"))
                .andExpect(status().isBadRequest());
    }
}
