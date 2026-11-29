package pl.edu.pwr.io.controller.me;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.controller.CurrentUserResolver;
import pl.edu.pwr.io.user.ConsentService;
import pl.edu.pwr.io.user.UserConsent;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Prawa RODO (Faza 4): eksport danych (art. 20), samodzielne usunięcie konta
 * (art. 17) i wersjonowane zgody (art. 7).
 */
@WebMvcTest(MeController.class)
@ActiveProfiles("test")
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc(addFilters = false)
@DisplayName("MeController – prawa RODO (Faza 4)")
class MeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserDataExportService exportService;

    @MockitoBean
    private AccountDeletionService deletionService;

    @MockitoBean
    private ConsentService consentService;

    @MockitoBean
    private CurrentUserResolver currentUser;

    @MockitoBean
    private AuditService auditService;

    @MockitoBean
    private pl.edu.pwr.io.RoutingAdminService routingAdminService;

    @BeforeEach
    void setUp() {
        when(currentUser.requireUserId()).thenReturn(7L);
    }

    @Test
    @DisplayName("Eksport danych zwraca dokument JSON + wpis audytu USER_DATA_EXPORTED")
    void dataExportReturnsDocument() throws Exception {
        when(exportService.exportFor(7L)).thenReturn(Map.of(
                "generatedAt", "2026-11-19T10:00:00",
                "profile", Map.of("id", 7, "email", "jan@example.pl")));

        mockMvc.perform(get("/api/me/data-export").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.id").value(7))
                .andExpect(jsonPath("$.profile.email").value("jan@example.pl"));

        verify(auditService).record(eq(AuditAction.USER_DATA_EXPORTED), eq(7L), eq("USER"),
                eq("USER"), eq(7L), any(), any());
    }

    @Test
    @DisplayName("Samodzielne usunięcie konta → raport kaskady anonimizacji")
    void selfDeletionReturnsSummary() throws Exception {
        when(deletionService.deleteAccount(eq(7L), eq(true), eq(7L), any()))
                .thenReturn(new AccountDeletionService.DeletionResult(7L, 2, 3, false));

        mockMvc.perform(delete("/api/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.futureParticipationsRemoved").value(2))
                .andExpect(jsonPath("$.sessionsRevoked").value(3));

        verify(deletionService).deleteAccount(eq(7L), eq(true), eq(7L), any());
    }

    @Test
    @DisplayName("Lista zgód zawiera typ, wersję dokumentu i datę akceptacji")
    void consentsListIsVersioned() throws Exception {
        UserConsent consent = new UserConsent(7L, UserConsent.PRIVACY_POLICY, "2026.11");
        consent.setAcceptedAt(java.time.LocalDateTime.of(2026, 11, 19, 12, 0));
        when(consentService.consentsFor(7L)).thenReturn(List.of(consent));

        mockMvc.perform(get("/api/me/consents").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("PRIVACY_POLICY"))
                .andExpect(jsonPath("$[0].documentVersion").value("2026.11"))
                .andExpect(jsonPath("$[0].acceptedAt").value("2026-11-19T12:00"));
    }

    @Test
    @DisplayName("Zapis zgody przyjmuje typ dokumentu i zwraca wersję")
    void acceptConsent() throws Exception {
        UserConsent consent = new UserConsent(7L, UserConsent.TERMS_OF_SERVICE, "2026.11");
        consent.setAcceptedAt(java.time.LocalDateTime.of(2026, 11, 19, 12, 0));
        when(consentService.record(7L, UserConsent.TERMS_OF_SERVICE)).thenReturn(consent);

        mockMvc.perform(post("/api/me/consents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentType\":\"TERMS_OF_SERVICE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentVersion").value("2026.11"));
    }
}
