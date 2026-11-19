package pl.edu.pwr.io.stats;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.gamification.GamificationDtos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agregacje dla otwartego dashboardu „Statystyki i Wyniki” oraz rankingów.
 * Dane pochodzą z rzeczywistej bazy: zgłoszenia (status, kategoria, pilność,
 * współrzędne → dzielnica) oraz inicjatywy zakończone.
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final StatsReadRepository repo;

    public record CategoryStat(String category, long total, long resolved, double resolutionRate) {
    }

    public record DistrictStat(String district, long total, long resolved, long inProgress,
                               long urgent, long initiativesCompleted,
                               double resolutionRate, String topCategory) {
    }

    public record SummaryStat(long total, long resolved, long inProgress, long submitted,
                              long urgent, long initiativesCompleted) {
    }

    @Transactional(readOnly = true)
    public SummaryStat summary() {
        List<StatsReadRepository.ComplaintRow> rows = repo.fetchComplaintRows();
        long completed = countCompletedInitiatives(rows);
        return new SummaryStat(
                rows.size(),
                count(rows, "RESOLVED"),
                count(rows, "IN_PROGRESS"),
                count(rows, "NEW") + count(rows, "ROUTED"),
                rows.stream().filter(StatsReadRepository.ComplaintRow::urgent).count(),
                completed);
    }

    @Transactional(readOnly = true)
    public List<DistrictStat> districts() {
        List<StatsReadRepository.ComplaintRow> rows = repo.fetchComplaintRows();
        Map<String, Long> initiativePerDistrict = initiativesPerDistrict(rows);

        Map<String, List<StatsReadRepository.ComplaintRow>> grouped = new LinkedHashMap<>();
        for (String name : List.of(WroclawDistricts.STARE_MIASTO, WroclawDistricts.SRODMIESCIE,
                WroclawDistricts.KRZYKI, WroclawDistricts.FABRYCZNA, WroclawDistricts.PSIE_POLE,
                WroclawDistricts.POZA_WROCLAWIEM)) {
            grouped.put(name, new ArrayList<>());
        }
        for (StatsReadRepository.ComplaintRow row : rows) {
            String district = (row.lat() == null || row.lng() == null)
                    ? WroclawDistricts.POZA_WROCLAWIEM
                    : WroclawDistricts.resolve(row.lng(), row.lat());
            grouped.computeIfAbsent(district, k -> new ArrayList<>()).add(row);
        }

        return grouped.entrySet().stream()
                .map(e -> {
                    List<StatsReadRepository.ComplaintRow> list = e.getValue();
                    long resolved = count(list, "RESOLVED");
                    double rate = list.isEmpty() ? 0 : Math.round(100.0 * resolved / list.size());
                    String top = topCategory(list);
                    return new DistrictStat(
                            e.getKey(),
                            list.size(),
                            resolved,
                            count(list, "IN_PROGRESS"),
                            list.stream().filter(StatsReadRepository.ComplaintRow::urgent).count(),
                            initiativePerDistrict.getOrDefault(e.getKey(), 0L),
                            rate,
                            top);
                })
                .sorted(Comparator.comparingLong(DistrictStat::total).reversed())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryStat> categories() {
        List<StatsReadRepository.ComplaintRow> rows = repo.fetchComplaintRows();
        Map<String, List<StatsReadRepository.ComplaintRow>> grouped = new LinkedHashMap<>();
        for (StatsReadRepository.ComplaintRow row : rows) {
            grouped.computeIfAbsent(row.category() == null ? "other" : row.category(),
                    k -> new ArrayList<>()).add(row);
        }
        return grouped.entrySet().stream()
                .map(e -> {
                    long resolved = count(e.getValue(), "RESOLVED");
                    double rate = e.getValue().isEmpty() ? 0 : Math.round(100.0 * resolved / e.getValue().size());
                    return new CategoryStat(e.getKey(), e.getValue().size(), resolved, rate);
                })
                .sorted(Comparator.comparingLong(CategoryStat::total).reversed())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<GamificationDtos.LeaderboardUserDto> topUsers(int limit) {
        List<StatsReadRepository.ComplaintRow> rows = repo.fetchComplaintRows();

        Map<Long, long[]> pointsAgg = new HashMap<>(); // userId → [points, participations, organized]
        for (Object[] row : repo.fetchPointsAggregates()) {
            Long userId = ((Number) row[0]).longValue();
            pointsAgg.put(userId, new long[]{
                    ((Number) row[1]).longValue(),
                    ((Number) row[2]).longValue(),
                    ((Number) row[3]).longValue()});
        }

        Map<Long, Long> resolvedPerAuthor = new HashMap<>();
        for (Object[] row : repo.fetchResolvedCountsPerAuthor()) {
            resolvedPerAuthor.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        Map<Long, String> names = new HashMap<>();
        for (Object[] row : repo.fetchUsersBasic()) {
            names.put(((Number) row[0]).longValue(),
                    ((String) row[1]) + " " + ((String) row[2]).charAt(0) + ".");
        }

        // Dzielnica użytkownika: lokalizacja jego najnowszego zgłoszenia
        Map<Long, StatsReadRepository.ComplaintRow> latestByUser = new HashMap<>();
        for (StatsReadRepository.ComplaintRow row : rows) {
            if (row.userId() != null) {
                latestByUser.put(row.userId(), row); // wiersze w kolejności rosnącej id
            }
        }

        return pointsAgg.entrySet().stream()
                .sorted(Map.Entry.<Long, long[]>comparingByValue(
                        (a, b) -> Long.compare(b[0], a[0])))
                .limit(limit)
                .map(e -> {
                    Long userId = e.getKey();
                    String district = "—";
                    StatsReadRepository.ComplaintRow latest = latestByUser.get(userId);
                    if (latest != null && latest.lat() != null && latest.lng() != null) {
                        String d = WroclawDistricts.resolve(latest.lng(), latest.lat());
                        if (WroclawDistricts.isKnownDistrict(d)) {
                            district = d;
                        }
                    }
                    long[] agg = e.getValue();
                    String name = names.getOrDefault(userId, "Mieszkaniec #" + userId);
                    String[] parts = name.split(" ", 2);
                    return new GamificationDtos.LeaderboardUserDto(
                            userId,
                            parts[0],
                            parts.length > 1 ? parts[1] : "",
                            district,
                            resolvedPerAuthor.getOrDefault(userId, 0L),
                            agg[1],
                            agg[2],
                            agg[0]);
                })
                .toList();
    }

    private static long count(List<StatsReadRepository.ComplaintRow> rows, String status) {
        return rows.stream().filter(r -> status.equals(r.status())).count();
    }

    private static String topCategory(List<StatsReadRepository.ComplaintRow> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (StatsReadRepository.ComplaintRow row : rows) {
            if (row.category() != null) {
                counts.merge(row.category(), 1L, Long::sum);
            }
        }
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("—");
    }

    private long countCompletedInitiatives(List<StatsReadRepository.ComplaintRow> complaintRows) {
        Map<Long, Double> coords = new HashMap<>();
        for (StatsReadRepository.ComplaintRow row : complaintRows) {
            if (row.lat() != null && row.lng() != null) {
                coords.put(row.id(), row.lng() + row.lat() * 1000);
            }
        }
        return repo.fetchInitiativeRows().stream()
                .filter(i -> "ZAKONCZONA".equals(i.state()))
                .filter(i -> coords.containsKey(i.complaintId()))
                .count();
    }

    private Map<String, Long> initiativesPerDistrict(List<StatsReadRepository.ComplaintRow> complaintRows) {
        Map<Long, StatsReadRepository.ComplaintRow> byId = new HashMap<>();
        for (StatsReadRepository.ComplaintRow row : complaintRows) {
            byId.put(row.id(), row);
        }
        Map<String, Long> result = new HashMap<>();
        for (StatsReadRepository.InitiativeRow initiative : repo.fetchInitiativeRows()) {
            StatsReadRepository.ComplaintRow row = byId.get(initiative.complaintId());
            if (row == null || !"ZAKONCZONA".equals(initiative.state())) {
                continue;
            }
            if (row.lat() == null || row.lng() == null) {
                continue;
            }
            String district = WroclawDistricts.resolve(row.lng(), row.lat());
            result.merge(district, 1L, Long::sum);
        }
        return result;
    }
}
