package pl.edu.pwr.io.controller.me;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.user.RefreshTokenService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserAnonymizationService;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.community.InitiativeService;
import pl.edu.pwr.io.UrgentVoteRepository;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kaskadowe usuwanie konta (Faza 4, RODO art. 17): przyszłe udziały, sesje,
 * anonimizacja PII, głosy pilności + audyt.
 */
@DisplayName("AccountDeletionService – kaskadowa anonimizacja konta (Faza 4)")
class AccountDeletionServiceTest {

    private UserRepository users;
    private UserAnonymizationService anonymization;
    private RefreshTokenService refreshTokens;
    private InitiativeService initiatives;
    private UrgentVoteRepository urgentVotes;
    private AuditService audit;
    private AccountDeletionService service;

    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        anonymization = mock(UserAnonymizationService.class);
        refreshTokens = mock(RefreshTokenService.class);
        initiatives = mock(InitiativeService.class);
        urgentVotes = mock(UrgentVoteRepository.class);
        audit = mock(AuditService.class);
        service = new AccountDeletionService(users, anonymization, refreshTokens,
                initiatives, urgentVotes, audit);

        user = new User();
        user.setId(5L);
        user.setEmail("jan@example.pl");
        user.setAdmin(false);
        when(users.findById(5L)).thenReturn(Optional.of(user));
        when(anonymization.anonymize(5L))
                .thenReturn(new UserAnonymizationService.AnonymizationResult(5L, 3));
    }

    @Test
    @DisplayName("Kaskada: przyszłe udziały → sesje → anonimizacja → głosy pilności → audyt")
    void cascadesAllDeletionSteps() {
        when(initiatives.withdrawFutureParticipations(5L)).thenReturn(2);

        AccountDeletionService.DeletionResult result =
                service.deleteAccount(5L, true, 5L, "ip-hash");

        assertEquals(5L, result.userId());
        assertEquals(2, result.futureParticipationsRemoved());
        assertEquals(3, result.sessionsRevoked());
        assertEquals(false, result.alreadyAnonymized());

        verify(initiatives).withdrawFutureParticipations(5L);
        verify(refreshTokens).revokeAllForUser(5L);
        verify(anonymization).anonymize(5L);
        verify(urgentVotes).deleteByUserId(5L);
        verify(audit).record(eq(AuditAction.USER_SELF_DELETED), eq(5L), eq("ADMIN"),
                eq("USER"), eq(5L), any(), eq("ip-hash"));
    }

    @Test
    @DisplayName("Usunięcie przez administratora → audyt USER_DELETED_BY_ADMIN")
    void adminDeletionIsAuditedDifferently() {
        when(initiatives.withdrawFutureParticipations(5L)).thenReturn(0);

        service.deleteAccount(5L, false, 9L, null);

        verify(audit).record(eq(AuditAction.USER_DELETED_BY_ADMIN), eq(9L), eq("ADMIN"),
                eq("USER"), eq(5L), any(), eq((String) null));
    }

    @Test
    @DisplayName("Konta administratora nie można usunąć")
    void adminAccountIsProtected() {
        user.setAdmin(true);

        assertThrows(pl.edu.pwr.io.common.BusinessException.class,
                () -> service.deleteAccount(5L, true, 5L, null));

        verify(anonymization, never()).anonymize(anyLong());
        verify(audit, never()).record(any(), any(), any(), any(), any(String.class), any(), any());
    }
}
