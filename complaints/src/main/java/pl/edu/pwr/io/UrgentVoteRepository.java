package pl.edu.pwr.io;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface UrgentVoteRepository extends JpaRepository<UrgentVote, Long> {

    Optional<UrgentVote> findByComplaintIdAndUserId(Long complaintId, Long userId);

    long countByComplaintId(Long complaintId);

    boolean existsByComplaintIdAndUserId(Long complaintId, Long userId);

    void deleteByComplaintIdAndUserId(Long complaintId, Long userId);

    /** Usunięcie głosów użytkownika przy anonimizacji konta (Faza 4, RODO). */
    void deleteByUserId(Long userId);

    /** Licznik głosów pilności dla wielu zgłoszeń naraz (listy zgłoszeń). */
    @Query("SELECT v.complaintId, COUNT(v) FROM UrgentVote v WHERE v.complaintId IN :complaintIds GROUP BY v.complaintId")
    List<Object[]> countByComplaintIds(@Param("complaintIds") List<Long> complaintIds);
}
