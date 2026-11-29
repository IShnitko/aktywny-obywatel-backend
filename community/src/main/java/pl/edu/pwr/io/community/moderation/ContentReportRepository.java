package pl.edu.pwr.io.community.moderation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ContentReportRepository extends JpaRepository<ContentReport, Long> {

    List<ContentReport> findByStatusOrderByCreatedAtDesc(ContentReport.ReportStatus status);

    long countByReporterIdAndCreatedAtAfter(Long reporterId, LocalDateTime after);

    /** Eksport danych użytkownika (RODO art. 20, Faza 4). */
    List<ContentReport> findByReporterId(Long reporterId);

    /** Liczba różnych zgłaszających dla danej wiadomości (WF-76). */
    @Query("select count(distinct r.reporterId) from ContentReport r where r.messageId = :messageId")
    long countDistinctReportersForMessage(@Param("messageId") Long messageId);
}
