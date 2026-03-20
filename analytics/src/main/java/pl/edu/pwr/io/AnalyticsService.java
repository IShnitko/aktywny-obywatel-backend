package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnalyticsService {

//    private final AnalyticsStatRepository repository;
//
//    @ApplicationModuleListener
//    public void onComplaintCreated(ComplaintCreatedEvent event) {
//        log.info("Analytics: complaint created, category={}", event.category());
//
//        AnalyticsStat stat = repository
//                .findByCategory(event.category())
//                .orElseGet(() -> AnalyticsStat.init(event.category()));
//
//        stat.incrementComplaints();
//        repository.save(stat);
//    }
//
//    @ApplicationModuleListener
//    public void onComplaintRouted(ComplaintRoutedEvent event) {
//        log.info("Analytics: complaint routed, complaintId={}", event.complaintId());
//
//        repository.findAll().stream()
//                .filter(s -> s.getTotalComplaints() > 0)
//                .findFirst()
//                .ifPresent(stat -> {
//                    stat.incrementRouted();
//                    repository.save(stat);
//                });
//    }
//
//    public List<AnalyticsStatDto> getStats() {
//        return repository.findAll().stream()
//                .map(s -> new AnalyticsStatDto(
//                        s.getCategory(),
//                        s.getTotalComplaints(),
//                        s.getTotalRouted()))
//                .toList();
//    }
}