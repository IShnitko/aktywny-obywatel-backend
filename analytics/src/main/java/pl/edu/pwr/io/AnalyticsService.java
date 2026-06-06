package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import java.util.List;


@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class AnalyticsService {

    private final AnalyticsStatRepository repository;

    @ApplicationModuleListener
    public void onComplaintCreated(ComplaintCreatedEvent event) {
        log.info("Analytics: Recording complaint creation for category: {}", event.category());
        
        AnalyticsStat stat = repository.findByCategory(event.category())
                .orElseGet(() -> {
                    AnalyticsStat newStat = AnalyticsStat.init(event.category());
                    return repository.save(newStat);
                });
        
        stat.incrementComplaints();
        repository.save(stat);
        log.info("Analytics: Updated statistics for category {}, total complaints: {}", 
                 event.category(), stat.getTotalComplaints());
    }

    @ApplicationModuleListener
    public void onComplaintRouted(ComplaintRoutedEvent event) {
        log.info("Analytics: Recording complaint routing");
        
        // Get all categories and increment routed count
        List<AnalyticsStat> stats = repository.findAll();
        for (AnalyticsStat stat : stats) {
            stat.incrementRouted();
            repository.save(stat);
        }
        log.info("Analytics: Updated routing statistics");
    }

    @Transactional(readOnly = true)
    public List<AnalyticsStatDto> getAll() {
        return repository.findAll()
                .stream()
                .map(stat -> new AnalyticsStatDto(
                        stat.getCategory(),
                        stat.getTotalComplaints(),
                        stat.getTotalRouted()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public AnalyticsStatDto getByCategory(String category) {
        AnalyticsStat stat = repository.findByCategory(category)
                .orElseThrow(() -> new RuntimeException("Category not found: " + category));
        return new AnalyticsStatDto(stat.getCategory(), stat.getTotalComplaints(), stat.getTotalRouted());
    }
}