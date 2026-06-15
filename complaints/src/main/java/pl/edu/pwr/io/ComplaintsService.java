package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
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
        if (request.address() == null) {
            throw new BusinessException("Address is required", HttpStatus.BAD_REQUEST);
        }

        Complaint complaint = new Complaint();
        complaint.setTitle(request.title());
        complaint.setAddress(convertAddressDto(request.address()));
        complaint.setCategory(request.category());
        complaint.setDescription(request.description());
        complaint.setUserId(request.userId());

        Complaint saved = repository.save(complaint);

        String displayName = saved.getAddress() != null ? saved.getAddress().getDisplayName() : null;
        ComplaintCreatedEvent event = new ComplaintCreatedEvent(
                saved.getId(),
                saved.getCategory(),
                displayName
        );
        events.publishEvent(event);
        log.info("Published: {}", event);

        ComplaintResponseDto complaintResponseDto = mapToDto(saved);
        log.info("Response: {}", complaintResponseDto);
        return complaintResponseDto;
    }

    @Transactional(readOnly = true)
    public ComplaintResponseDto getById(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> {
                    log.error("Complaint not found with id: {}", id);
                    return new BusinessException("Complaint not found", HttpStatus.NOT_FOUND);
                });
        return mapToDto(c);
    }

    public void incrementViewCount(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        c.incrementViewCount();
        repository.save(c);
    }

    public List<ComplaintResponseDto> getAll() {
        return repository.findAll()
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    public void deleteComplaint(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        // Note: attachments should ideally be deleted via an event or the fileUploadService.
        // We'll publish an event so the web module can delete attachments in MinIO.
        // Actually, we can just let the frontend/admin handle attachments deletion or do it later.
        repository.delete(c);
        log.info("Deleted complaint {}", id);
    }

    public ComplaintResponseDto updateComplaint(Long id, ComplaintUpdateDto request) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        
        if (request.title() != null) c.setTitle(request.title());
        if (request.description() != null) c.setDescription(request.description());
        if (request.category() != null) c.setCategory(request.category());
        if (request.status() != null) c.setStatus(request.status());

        Complaint saved = repository.save(c);
        log.info("Updated complaint {}", saved.getId());
        return mapToDto(saved);
    }

    private ComplaintResponseDto mapToDto(Complaint complaint) {
        return new ComplaintResponseDto(
                complaint.getId(),
                complaint.getTitle(),
                convertAddressDataToDto(complaint.getAddress()),
                complaint.getCategory(),
                complaint.getDescription(),
                complaint.getStatus(),
                complaint.getCreatedAt(),
                complaint.getUpdatedAt(),
                complaint.getUserId(),
                complaint.getViewCount()
        );
    }

    private AddressData convertAddressDto(AddressDto addressDto) {
        if (addressDto == null) {
            return null;
        }
        return new AddressData(
                addressDto.displayName(),
                addressDto.latitude(),
                addressDto.longitude(),
                addressDto.osmPlaceId(),
                addressDto.street(),
                addressDto.houseNumber(),
                addressDto.city(),
                addressDto.postalCode(),
                addressDto.country()
        );
    }

    private AddressDto convertAddressDataToDto(AddressData addressData) {
        if (addressData == null) {
            return null;
        }
        return new AddressDto(
                addressData.getDisplayName(),
                addressData.getLatitude(),
                addressData.getLongitude(),
                addressData.getOsmPlaceId(),
                addressData.getStreet(),
                addressData.getHouseNumber(),
                addressData.getCity(),
                addressData.getPostalCode(),
                addressData.getCountry()
        );
    }
}
