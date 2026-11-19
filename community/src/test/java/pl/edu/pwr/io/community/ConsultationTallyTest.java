package pl.edu.pwr.io.community;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.consultation.ConsultationTally;
import pl.edu.pwr.io.community.consultation.ConsultationVote;
import pl.edu.pwr.io.community.VoteOption;
import pl.edu.pwr.io.community.SelfOrganizationLevel;
import pl.edu.pwr.io.community.CommunityParams;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Reguły wyznaczania wyniku konsultacji (WF-37): kworum liczone bez „brak zdania”,
 * próg poparcia 60% wśród głosów merytorycznych, kategoria warunkowa → moderator (WF-38).
 */
class ConsultationTallyTest {

    private final CommunityParams params = CommunityParams.defaults();

    private List<ConsultationVote> votes(int possible, int needsInstitution, int noOpinion) {
        List<ConsultationVote> votes = new ArrayList<>();
        for (int i = 0; i < possible; i++) {
            votes.add(new ConsultationVote(1L, (long) i, VoteOption.POSSIBLE_BY_RESIDENTS));
        }
        for (int i = 0; i < needsInstitution; i++) {
            votes.add(new ConsultationVote(1L, 100L + i, VoteOption.NEEDS_INSTITUTION));
        }
        for (int i = 0; i < noOpinion; i++) {
            votes.add(new ConsultationVote(1L, 200L + i, VoteOption.NO_OPINION));
        }
        return votes;
    }

    @Test
    @DisplayName("Kworum (5) i 60% poparcia → APPROVED dla kategorii dozwolonej")
    void approvedWhenQuorumAndThresholdMet() {
        // 3 „możliwe” z 5 merytorycznych = 60%
        ConsultationResult result = ConsultationTally.evaluate(
                votes(3, 2, 0), SelfOrganizationLevel.ALLOWED, params);
        assertEquals(ConsultationResult.APPROVED, result);
    }

    @Test
    @DisplayName("Za mało głosów merytorycznych (4 < 5) → REJECTED mimo 100% poparcia")
    void rejectedWithoutQuorum() {
        ConsultationResult result = ConsultationTally.evaluate(
                votes(4, 0, 0), SelfOrganizationLevel.ALLOWED, params);
        assertEquals(ConsultationResult.REJECTED, result);
    }

    @Test
    @DisplayName("Głosy „brak zdania” nie liczą się do kworum ani poparcia")
    void noOpinionVotesDoNotCount() {
        // 4 merytoryczne + 10 „brak zdania” = wciąż za mało kworum
        ConsultationResult result = ConsultationTally.evaluate(
                votes(4, 0, 10), SelfOrganizationLevel.ALLOWED, params);
        assertEquals(ConsultationResult.REJECTED, result);
    }

    @Test
    @DisplayName("Poparcie poniżej 60% → REJECTED")
    void rejectedBelowThreshold() {
        // 3 „możliwe” z 6 merytorycznych = 50% < 60%
        ConsultationResult result = ConsultationTally.evaluate(
                votes(3, 3, 0), SelfOrganizationLevel.ALLOWED, params);
        assertEquals(ConsultationResult.REJECTED, result);
    }

    @Test
    @DisplayName("Kategoria warunkowa: pozytywny wynik → AWAITING_MODERATOR (WF-38)")
    void conditionalCategoryRequiresModerator() {
        ConsultationResult result = ConsultationTally.evaluate(
                votes(3, 2, 0), SelfOrganizationLevel.CONDITIONAL, params);
        assertEquals(ConsultationResult.AWAITING_MODERATOR, result);
    }

    @Test
    @DisplayName("Granica progu: dokładnie 60% przechodzi")
    void exactThresholdPasses() {
        // 6 „możliwych” z 10 = 60% → APPROVED
        ConsultationResult result = ConsultationTally.evaluate(
                votes(6, 4, 0), SelfOrganizationLevel.ALLOWED, params);
        assertEquals(ConsultationResult.APPROVED, result);
    }
}
