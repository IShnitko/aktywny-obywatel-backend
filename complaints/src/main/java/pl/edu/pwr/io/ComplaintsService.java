package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ComplaintsService {

    private final ComplaintRepository repository;
    private final ApplicationEventPublisher events;  // Spring стандартный

    public ComplaintResponseDto create(ComplaintRequestDto request) {

        // 1. сохраняем в БД через JPA — всё стандартно
        Complaint complaint = new Complaint();
        complaint.setTitle(request.title());
        complaint.setAddress(request.address());
        complaint.setCategory(request.category());
        Complaint saved = repository.save(complaint);

        // 2. публикуем событие — Modulith запишет в event_publication
        //    АТОМАРНО с этой транзакцией
        ComplaintCreatedEvent event = new ComplaintCreatedEvent(
                saved.getId(),
                saved.getCategory(),
                saved.getAddress()
        );
        events.publishEvent(event);
        log.info("Logged publishing event: " + event);

        ComplaintResponseDto complaintResponseDto = new ComplaintResponseDto(saved.getId(), saved.getStatus());
        log.info("Response: " + complaintResponseDto);
        return complaintResponseDto;
    }

    // публичный метод для web контроллера
    @Transactional(readOnly = true)
    public ComplaintResponseDto getById(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Complaint not found"));
        return new ComplaintResponseDto(c.getId(), c.getStatus());
    }

    public List<ComplaintResponseDto> getAll() {
        return repository.findAll()
                .stream()
                .map(o -> new ComplaintResponseDto(
                        o.getId(),
                        o.getStatus()
                ))
                .toList();
    }
}
