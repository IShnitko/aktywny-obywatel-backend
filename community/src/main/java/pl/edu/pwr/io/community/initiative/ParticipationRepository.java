package pl.edu.pwr.io.community.initiative;

import pl.edu.pwr.io.community.ParticipationAnswer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    Optional<Participation> findByInitiativeIdAndUserId(Long initiativeId, Long userId);

    List<Participation> findByInitiativeId(Long initiativeId);

    long countByInitiativeIdAndAnswerAndNeedsReconfirmFalseAndWaitlistedFalse(
            Long initiativeId, ParticipationAnswer answer);

    long countByInitiativeIdAndAnswer(Long initiativeId, ParticipationAnswer answer);

    List<Participation> findByInitiativeIdAndAnswerOrderByDeclaredAtAsc(Long initiativeId, ParticipationAnswer answer);

    List<Participation> findByUserId(Long userId);

    List<Participation> findByInitiativeIdAndNeedsReconfirmTrue(Long initiativeId);
}
