package pl.edu.pwr.io.community.initiative;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InitiativeRepository extends JpaRepository<Initiative, Long> {

    Optional<Initiative> findFirstByComplaintIdAndStateIn(Long complaintId, List<InitiativeState> states);

    List<Initiative> findByComplaintIdOrderByCreatedAtDesc(Long complaintId);

    List<Initiative> findByOrganizerId(Long organizerId);

    /** Inicjatywy do przypomnienia (WF-70) i do automatycznego anulowania (WF-62, S6). */
    List<Initiative> findByStateInAndStartsAtBetween(List<InitiativeState> states,
                                                     LocalDateTime from,
                                                     LocalDateTime to);

    List<Initiative> findByStateInAndStartsAtBefore(List<InitiativeState> states, LocalDateTime moment);

    /** Zakończone inicjatywy w zadanym promieniu (WF-73) – filtrowanie geometryczne w serwisie. */
    List<Initiative> findByStateInAndStartsAtAfter(List<InitiativeState> states, LocalDateTime moment);

    @Query("select i from Initiative i where i.state in :states and i.complaintId in :complaintIds")
    List<Initiative> findActiveByComplaintIds(@Param("states") List<InitiativeState> states,
                                              @Param("complaintIds") List<Long> complaintIds);

    long countByStateIn(List<InitiativeState> states);

    long countByOrganizerIdAndCreatedAtAfter(Long organizerId, LocalDateTime after);
}
