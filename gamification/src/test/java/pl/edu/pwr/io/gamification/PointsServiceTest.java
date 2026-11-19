package pl.edu.pwr.io.gamification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("PointsService Unit Tests")
class PointsServiceTest {

    @Mock
    private PointsLedgerRepository ledger;

    @InjectMocks
    private PointsService pointsService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(ledger.sumByUserId(any())).thenReturn(20L);
    }

    @Test
    @DisplayName("Awarding points for a new reason+ref creates a ledger entry")
    void awardCreatesEntry() {
        when(ledger.findFirstByUserIdAndReasonAndRefId(7L, "CREATE_REPORT", 42L)).thenReturn(Optional.empty());

        pointsService.award(7L, PointsReason.CREATE_REPORT, 42L);

        verify(ledger).save(argThat(e -> e.getUserId() == 7L
                && "CREATE_REPORT".equals(e.getReason())
                && e.getAmount() == 20
                && e.getRefId() == 42L));
    }

    @Test
    @DisplayName("Awarding twice for the same reason+ref is idempotent")
    void awardIsIdempotent() {
        when(ledger.findFirstByUserIdAndReasonAndRefId(7L, "VOTE", 42L))
                .thenReturn(Optional.of(PointsLedger.of(7L, "VOTE", 5, 42L)));

        pointsService.award(7L, PointsReason.VOTE, 42L);

        verify(ledger, never()).save(any(PointsLedger.class));
    }

    @Test
    @DisplayName("ComplaintCreatedEvent grants +20 to the author")
    void complaintCreatedEventAwardsAuthor() {
        when(ledger.findFirstByUserIdAndReasonAndRefId(3L, "CREATE_REPORT", 99L)).thenReturn(Optional.empty());

        pointsService.onComplaintCreated(new ComplaintCreatedEvent(99L, 3L, "roads", "Testowa 1", false));

        verify(ledger).save(argThat(e -> e.getAmount() == 20 && e.getUserId() == 3L));
    }

    @Test
    @DisplayName("Self-award of VOTE is allowed; awarding another user needs moderator role")
    void selfAwardVsModeratorAward() {
        // własne punkty za głos — OK
        assertDoesNotThrow(() -> pointsService.awardForAction(
                5L, "VOTE", 10L, null, false));
        // przyznanie innemu użytkownikowi bez roli — zabronione
        assertThrows(BusinessException.class, () -> pointsService.awardForAction(
                5L, "VOTE", 10L, 8L, false));
        // moderator może przyznać innemu
        assertDoesNotThrow(() -> pointsService.awardForAction(
                1L, "VOTE", 10L, 8L, true));
    }

    @Test
    @DisplayName("CREATE_REPORT cannot be self-awarded from the API (system-only)")
    void createReportIsSystemOnly() {
        assertThrows(BusinessException.class, () -> pointsService.awardForAction(
                5L, "CREATE_REPORT", 10L, null, false));
    }
}
