package pl.edu.pwr.io.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    List<AuditLog> findBySubjectIdOrderByOccurredAtDesc(Long subjectId);
}
