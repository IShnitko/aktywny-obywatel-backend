package pl.edu.pwr.io.stats;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repozytorium odczytów agregujących dla strony „Statystyki i Wyniki” oraz
 * rankingów. Wyłącznie zapytania SQL natywne (read-only) — tablice complaints,
 * points_ledger i community_initiative należą do innych modułów, więc bez
 * mapowania encji, tylko projekcje wierszy Object[].
 */
@Repository
@RequiredArgsConstructor
public class StatsReadRepository {

    private final jakarta.persistence.EntityManager em;

    public record ComplaintRow(Long id, Long userId, Double lat, Double lng,
                               String status, String category, boolean urgent) {
    }

    public record InitiativeRow(Long complaintId, String state, Long organizerId) {
    }

    /** Minimalny zestaw danych zgłoszeń do agregacji w Javie (mała baza demo). */
    @SuppressWarnings("unchecked")
    public List<ComplaintRow> fetchComplaintRows() {
        List<Object[]> rows = em.createNativeQuery("""
                SELECT id, user_id, latitude, longitude, status, category, urgent
                FROM complaints
                """).getResultList();
        return rows.stream().map(r -> new ComplaintRow(
                asLong(r[0]), asLong(r[1]), asDouble(r[2]), asDouble(r[3]),
                (String) r[4], (String) r[5], Boolean.TRUE.equals(r[6]) || Integer.valueOf(1).equals(r[6])
        )).toList();
    }

    /** Inicjatywy z odwołaniem do zgłoszenia — do liczenia akcji w dzielnicach. */
    @SuppressWarnings("unchecked")
    public List<InitiativeRow> fetchInitiativeRows() {
        List<Object[]> rows = em.createNativeQuery("""
                SELECT complaint_id, state, organizer_id
                FROM community_initiative
                """).getResultList();
        return rows.stream().map(r -> new InitiativeRow(asLong(r[0]), (String) r[1], asLong(r[2]))).toList();
    }

    /** Ranking mieszkańców: suma punktów, udział i organizacja z księgi punktów. */
    @SuppressWarnings("unchecked")
    public List<Object[]> fetchPointsAggregates() {
        return em.createNativeQuery("""
                SELECT l.user_id,
                       COALESCE(SUM(l.amount), 0),
                       COUNT(CASE WHEN l.reason = 'JOIN_INITIATIVE' THEN 1 END),
                       COUNT(CASE WHEN l.reason = 'ORGANIZE_SUCCESS' THEN 1 END)
                FROM points_ledger l
                GROUP BY l.user_id
                """).getResultList();
    }

    /** Liczba rozwiązanych zgłoszeń per autor (id użytkownika → count). */
    @SuppressWarnings("unchecked")
    public List<Object[]> fetchResolvedCountsPerAuthor() {
        return em.createNativeQuery("""
                SELECT user_id, COUNT(*)
                FROM complaints
                WHERE status = 'RESOLVED' AND user_id IS NOT NULL
                GROUP BY user_id
                """).getResultList();
    }

    /** Dane kont użytkowników do rankingu (bez wrażliwych pól). */
    @SuppressWarnings("unchecked")
    public List<Object[]> fetchUsersBasic() {
        return em.createNativeQuery("""
                SELECT id, first_name, last_name
                FROM users
                WHERE is_blocked = FALSE
                """).getResultList();
    }

    private static Long asLong(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static Double asDouble(Object v) {
        return v == null ? null : ((Number) v).doubleValue();
    }
}
