package pl.edu.pwr.io.community.consultation;

import pl.edu.pwr.io.community.VoteOption;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConsultationVoteRepository extends JpaRepository<ConsultationVote, Long> {

    Optional<ConsultationVote> findByConsultationIdAndUserId(Long consultationId, Long userId);

    List<ConsultationVote> findByConsultationId(Long consultationId);

    long countByConsultationIdAndOption(Long consultationId, VoteOption option);
}
