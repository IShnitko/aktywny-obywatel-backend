package pl.edu.pwr.io.community.consultation;

import pl.edu.pwr.io.community.VoteOption;

import pl.edu.pwr.io.community.SelfOrganizationLevel;
import pl.edu.pwr.io.community.CommunityParams;

import java.util.List;

/**
 * Czysta logika wyznaczania wyniku konsultacji (WF-37, WF-38):
 * kworum liczone bez głosów „brak zdania”, próg poparcia liczony wśród głosów merytorycznych.
 * Wydzielona jako metoda statyczna, aby łatwo ją przetestować jednostkowo.
 */
public final class ConsultationTally {

    private ConsultationTally() {
    }

    public static ConsultationResult evaluate(
            List<ConsultationVote> votes,
            SelfOrganizationLevel policyLevel,
            CommunityParams params) {

        long possible = votes.stream().filter(v -> v.getOption() == VoteOption.POSSIBLE_BY_RESIDENTS).count();
        long needsInstitution = votes.stream().filter(v -> v.getOption() == VoteOption.NEEDS_INSTITUTION).count();
        long substantive = possible + needsInstitution;

        boolean quorumMet = substantive >= params.consultationQuorum();
        boolean supportMet = substantive > 0
                && possible * 100 >= params.consultationApprovalPercent() * substantive;

        if (quorumMet && supportMet) {
            // Kategoria warunkowa wymaga dodatkowo akceptacji moderatora (WF-38)
            return policyLevel == SelfOrganizationLevel.CONDITIONAL
                    ? ConsultationResult.AWAITING_MODERATOR
                    : ConsultationResult.APPROVED;
        }
        return ConsultationResult.REJECTED;
    }
}
