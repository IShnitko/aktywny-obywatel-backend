package pl.edu.pwr.io.community.consultation;

import pl.edu.pwr.io.community.VoteOption;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConsultationVoteRepository extends JpaRepository<ConsultationVote, Long> {

    Optional<ConsultationVote> findByConsultationIdAndUserId(Long consultationId, Long userId);

    List<ConsultationVote> findByConsultationId(Long consultationId);

    /** Eksport danych użytkownika (RODO art. 20, Faza 4). */
    List<ConsultationVote> findByUserId(Long userId);

    long countByConsultationIdAndOption(Long consultationId, VoteOption option);
}
