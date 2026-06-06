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
    private final ApplicationEventPublisher events;

    public ComplaintResponseDto create(ComplaintRequestDto request) {

        Complaint complaint = new Complaint();
        complaint.setTitle(request.title());
        complaint.setAddress(request.address());
        complaint.setCategory(request.category());
        complaint.setDescription(request.description());
        Complaint saved = repository.save(complaint);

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

    @Transactional(readOnly = true)
    public ComplaintResponseDto getById(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("Complaint not found"));
        return mapToDto(c);
    }

    public List<ComplaintResponseDto> getAll() {
        return repository.findAll()
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    private ComplaintResponseDto mapToDto(Complaint complaint) {
        return new ComplaintResponseDto(
                complaint.getId(),
                complaint.getTitle(),
                complaint.getAddress(),
                complaint.getCategory(),
                complaint.getDescription(),
                complaint.getStatus(),
                complaint.getCreatedAt(),
                complaint.getUpdatedAt()
        );
    }
}
