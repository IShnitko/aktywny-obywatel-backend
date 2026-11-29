package pl.edu.pwr.io.community.message;

import pl.edu.pwr.io.community.ParticipationAnswer;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface DiscussionMessageRepository extends JpaRepository<DiscussionMessage, Long> {

    /** Stronicowanie kursorowe od najnowszych (WF-45): wiadomości o id mniejszym od kursora. */
    @Query("select m from DiscussionMessage m where m.complaintId = :complaintId " +
            "and (:before is null or m.id < :before) order by m.id desc")
    List<DiscussionMessage> findPage(@Param("complaintId") Long complaintId,
                                     @Param("before") Long before,
                                     Pageable pageable);

    long countByComplaintIdAndHiddenFalseAndDeletedFalse(Long complaintId);

    /** Limit szybkości wysyłania wiadomości (WNF-29). */
    long countByAuthorIdAndCreatedAtAfter(Long authorId, LocalDateTime after);

    List<DiscussionMessage> findByComplaintIdAndPinnedTrue(Long complaintId);

    List<DiscussionMessage> findByComplaintId(Long complaintId);

    /** Eksport danych użytkownika (RODO art. 20, Faza 4). */
    List<DiscussionMessage> findByAuthorId(Long authorId);
}
