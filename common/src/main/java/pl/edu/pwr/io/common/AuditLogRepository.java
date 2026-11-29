package pl.edu.pwr.io.common;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * Repozytorium dziennika audytu — świadomie BEZ metod modyfikujących/usuwających.
 * Dozwolone: wstawienie nowego wpisu (save nowej encji) i odczyt z filtrami.
 * (Append-only, Faza 4.)
 */
@Repository
public interface AuditLogRepository
        extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    interface Specifications {

        static Specification<AuditLog> withFilters(
                AuditAction action,
                Long actorId,
                String actorRole,
                String targetType,
                String targetId,
                LocalDateTime from,
                LocalDateTime to) {

            return (root, query, cb) -> {
                var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
                if (action != null) {
                    predicates.add(cb.equal(root.get("action"), action.name()));
                }
                if (actorId != null) {
                    predicates.add(cb.equal(root.get("actorId"), actorId));
                }
                if (actorRole != null && !actorRole.isBlank()) {
                    predicates.add(cb.equal(root.get("actorRole"), actorRole));
                }
                if (targetType != null && !targetType.isBlank()) {
                    predicates.add(cb.equal(root.get("targetType"), targetType));
                }
                if (targetId != null && !targetId.isBlank()) {
                    predicates.add(cb.equal(root.get("targetId"), targetId));
                }
                if (from != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"), from));
                }
                if (to != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("timestamp"), to));
                }
                return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
            };
        }
    }
}
