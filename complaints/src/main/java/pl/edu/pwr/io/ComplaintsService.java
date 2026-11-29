package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ComplaintManualRouteRequestedEvent;
import pl.edu.pwr.io.events.ComplaintStatusChangedEvent;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ComplaintsService {

    private final ComplaintRepository repository;
    private final ComplaintHistoryRepository historyRepository;
    private final UrgentVoteRepository urgentVoteRepository;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public List<String> getPopularTopics(int limit) {
        return repository.findPopularTopics(org.springframework.data.domain.PageRequest.of(0, limit));
    }

    public ComplaintResponseDto create(ComplaintRequestDto request) {
        if (request.address() == null) {
            throw new BusinessException("Address is required", HttpStatus.BAD_REQUEST);
        }

        if (request.userId() != null) {
            long dailyCount = repository.countByUserIdAndCreatedAtAfter(
                    request.userId(),
                    LocalDate.now().atStartOfDay()
            );
            if (dailyCount >= 3) {
                throw new BusinessException("Przekroczono dzienny limit 3 zgłoszeń", HttpStatus.TOO_MANY_REQUESTS);
            }
        }

        Complaint complaint = new Complaint();
        complaint.setTitle(request.title());
        complaint.setAddress(convertAddressDto(request.address()));
        complaint.setCategory(request.category());
        complaint.setDescription(request.description());
        complaint.setUrgent(Boolean.TRUE.equals(request.urgent()));
        complaint.setUserId(request.userId());

        Complaint saved = repository.save(complaint);

        ComplaintHistory history = new ComplaintHistory();
        history.setComplaint(saved);
        history.setOldStatus(null);
        history.setNewStatus(saved.getStatus());
        history.setSource("SYSTEM");
        history.setComment("Zgłoszenie zostało przyjęte przez system.");
        history.setChangerId(request.userId());
        historyRepository.save(history);

        String displayName = saved.getAddress() != null ? saved.getAddress().getDisplayName() : null;
        ComplaintCreatedEvent event = new ComplaintCreatedEvent(
                saved.getId(),
                saved.getUserId(),
                saved.getCategory(),
                displayName,
                saved.isUrgent()
        );
        events.publishEvent(event);
        log.info("Published: {}", event);

        ComplaintResponseDto complaintResponseDto = mapToDto(saved, true);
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
        return mapToDto(c, true);
    }

    public void incrementViewCount(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        c.incrementViewCount();
        repository.save(c);
    }

    public PagedResponseDto<ComplaintResponseDto> getAll(ComplaintStatus status, String search, Pageable pageable) {
        return getAll(status, search, pageable, false);
    }

    /**
     * Lista zgłoszeń z wyszukiwaniem. Retencja (Faza 4): zarchiwizowane widoczne
     * wyłącznie dla panelu administratora (includeArchived=true).
     */
    public PagedResponseDto<ComplaintResponseDto> getAll(ComplaintStatus status, String search,
                                                         Pageable pageable, boolean includeArchived) {
        org.springframework.data.jpa.domain.Specification<Complaint> spec = (root, query, cb) -> {
            java.util.List<jakarta.persistence.criteria.Predicate> predicates = new java.util.ArrayList<>();
            if (!includeArchived) {
                predicates.add(cb.isFalse(root.get("archived")));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (search != null && !search.trim().isEmpty()) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Complaint> page = repository.findAll(spec, pageable);
        List<ComplaintResponseDto> dtoList = page.stream().map(c -> mapToDto(c, false)).toList();
        return new PagedResponseDto<>(dtoList, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    public PagedResponseDto<ComplaintResponseDto> getMyReports(Long userId, Pageable pageable) {
        Page<Complaint> page = repository.findByUserId(userId, pageable);
        List<ComplaintResponseDto> dtoList = page.stream().map(c -> mapToDto(c, false)).toList();
        return new PagedResponseDto<>(dtoList, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    public List<ComplaintResponseDto> getMapReports(Double minLat, Double maxLat, Double minLng, Double maxLng) {
        return repository.findByAddressLatitudeBetweenAndAddressLongitudeBetween(minLat, maxLat, minLng, maxLng)
                .stream()
                .filter(c -> !c.isArchived())
                .map(c -> mapToDto(c, false))
                .toList();
    }

    public void deleteComplaint(Long id) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        // Note: attachments should ideally be deleted via an event or the fileUploadService.
        // We'll publish an event so the web module can delete attachments in MinIO.
        // Actually, we can just let the frontend/admin handle attachments deletion or do it later.
        repository.delete(c);
        // Faza 4 (audyt): usunięcie zgłoszenia z portalu (aktor uzupełniany w warstwie web).
        audit.record(AuditAction.COMPLAINT_DELETED, null, "ADMIN", "COMPLAINT", id,
                Map.of("title", String.valueOf(c.getTitle())), null);
        log.info("Deleted complaint {}", id);
    }

    public ComplaintResponseDto updateComplaint(Long id, ComplaintUpdateDto request, String source, Long changerId) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));
        
        ComplaintStatus oldStatus = c.getStatus();

        if (request.title() != null) c.setTitle(request.title());
        if (request.description() != null) c.setDescription(request.description());
        if (request.category() != null) c.setCategory(request.category());
        if (request.status() != null) c.setStatus(request.status());

        Complaint saved = repository.save(c);

        if (request.status() != null && oldStatus != saved.getStatus()) {
            ComplaintHistory history = new ComplaintHistory();
            history.setComplaint(saved);
            history.setOldStatus(oldStatus);
            history.setNewStatus(saved.getStatus());
            history.setSource(source);
            history.setComment(request.comment());
            history.setChangerId(changerId);
            historyRepository.save(history);

            // Faza 4 (audyt): zmiana statusu zgłoszenia przez administratora/moderatora.
            audit.record(AuditAction.COMPLAINT_STATUS_CHANGED, changerId, "ADMIN", "COMPLAINT",
                    saved.getId(), Map.of(
                            "oldStatus", String.valueOf(oldStatus),
                            "newStatus", String.valueOf(saved.getStatus()),
                            "source", String.valueOf(source)),
                    null);
        }

        if (request.department() != null) {
            String newDept = request.department().trim().isEmpty() ? null : request.department();
            String oldDept = c.getAssignedDepartment();
            if ((newDept == null && oldDept != null) || (newDept != null && !newDept.equals(oldDept))) {
                c.setAssignedDepartment(newDept);
                saved = repository.save(c);

                ComplaintHistory history = new ComplaintHistory();
                history.setComplaint(saved);
                history.setOldStatus(saved.getStatus());
                history.setNewStatus(saved.getStatus());
                history.setSource(source);
                history.setComment("Ręczne przekierowanie zgłoszenia do wydziału: " + (newDept != null ? newDept : "Brak"));
                history.setChangerId(changerId);
                historyRepository.save(history);

                // Faza 4 (audyt): ręczne przekierowanie zgłoszenia do innego wydziału.
                audit.record(AuditAction.COMPLAINT_MANUAL_ROUTE, changerId, "ADMIN", "COMPLAINT",
                        saved.getId(), Map.of(
                                "oldDepartment", String.valueOf(oldDept),
                                "newDepartment", String.valueOf(newDept)),
                        null);

                String displayName = saved.getAddress() != null ? saved.getAddress().getDisplayName() : null;
                ComplaintManualRouteRequestedEvent event = new ComplaintManualRouteRequestedEvent(
                        saved.getId(),
                        saved.getCategory(),
                        displayName,
                        saved.isUrgent(),
                        newDept,
                        oldDept
                );
                events.publishEvent(event);
                log.info("Published: {}", event);
            }
        }

        log.info("Updated complaint {}", saved.getId());
        return mapToDto(saved, true);
    }

    /**
     * Zgłoszenia o podanych ID (widok urzędu — lista zgłoszeń skierowanych do działu).
     * Opcjonalnie filtruje po statusie.
     */
    @Transactional(readOnly = true)
    public List<ComplaintResponseDto> getByIds(List<Long> ids, ComplaintStatus statusFilter) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return repository.findAllById(ids).stream()
                .filter(c -> statusFilter == null || c.getStatus() == statusFilter)
                .sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                .map(c -> mapToDto(c, false))
                .toList();
    }

    /**
     * Zmiana statusu zgłoszenia przez urząd (potwierdzenie/rozwiązanie).
     * Zapisuje wpis w historii ze źródłem działu i publikuje zdarzenie dla notyfikacji.
     */
    public ComplaintResponseDto changeStatusByDepartment(
            Long complaintId, ComplaintStatus newStatus, String departmentCode,
            String departmentEmail, String comment) {

        if (newStatus == null) {
            throw new BusinessException("Status is required", HttpStatus.BAD_REQUEST);
        }

        Complaint c = repository.findById(complaintId)
                .orElseThrow(() -> new BusinessException("Complaint not found", HttpStatus.NOT_FOUND));

        ComplaintStatus oldStatus = c.getStatus();
        c.setStatus(newStatus);
        Complaint saved = repository.save(c);

        if (oldStatus != newStatus) {
            ComplaintHistory history = new ComplaintHistory();
            history.setComplaint(saved);
            history.setOldStatus(oldStatus);
            history.setNewStatus(newStatus);
            history.setSource("DEPARTMENT:" + departmentCode);
            history.setComment(comment);
            historyRepository.save(history);

            // Faza 4 (audyt): zmiana statusu przez urząd — aktor to instytucja (brak konta).
            audit.record(AuditAction.COMPLAINT_STATUS_CHANGED, null, "OFFICER", "COMPLAINT",
                    saved.getId(), Map.of(
                            "oldStatus", String.valueOf(oldStatus),
                            "newStatus", String.valueOf(newStatus),
                            "departmentCode", String.valueOf(departmentCode)),
                    null);
        }

        events.publishEvent(new ComplaintStatusChangedEvent(
                saved.getId(),
                newStatus.name(),
                departmentCode,
                departmentEmail,
                comment
        ));
        log.info("Complaint #{} status changed to {} by department {}", complaintId, newStatus, departmentCode);

        return mapToDto(saved, true);
    }

    private ComplaintResponseDto mapToDto(Complaint complaint, boolean includeHistory) {
        List<ComplaintHistoryDto> historyList = java.util.List.of();

        if (includeHistory) {
            historyList = historyRepository.findByComplaintIdOrderByCreatedAtDesc(complaint.getId())
                    .stream()
                    .map(h -> new ComplaintHistoryDto(
                            h.getOldStatus(),
                            h.getNewStatus(),
                            h.getSource(),
                            h.getComment(),
                            h.getCreatedAt()
                    ))
                    .toList();
        }

        Long firstAttachmentId = null;
        if (complaint.getAttachments() != null && !complaint.getAttachments().isEmpty()) {
            firstAttachmentId = complaint.getAttachments().get(0).getId();
        }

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
                complaint.getAssignedDepartment(),
                complaint.getViewCount(),
                complaint.isUrgent(),
                urgentVoteRepository.countByComplaintId(complaint.getId()),
                firstAttachmentId,
                historyList
        );
    }

    /**
     * Potwierdzenie / odwołanie pilności zgłoszenia przez mieszkańca (gamifikacja).
     * Pierwsze potwierdzenie trwale oznacza zgłoszenie jako pilne; odwołanie
     * usuwa tylko głos tego użytkownika.
     */
    public UrgentStatusDto setUrgentConfirmation(Long complaintId, Long userId, boolean confirmed) {
        Complaint complaint = repository.findById(complaintId)
                .orElseThrow(() -> new BusinessException("Zgłoszenie nie istnieje", HttpStatus.NOT_FOUND));

        boolean alreadyVoted = urgentVoteRepository.existsByComplaintIdAndUserId(complaintId, userId);
        if (confirmed && !alreadyVoted) {
            urgentVoteRepository.save(UrgentVote.of(complaintId, userId));
            if (!complaint.isUrgent()) {
                complaint.setUrgent(true);
                repository.save(complaint);
            }
            log.info("Complaint #{} confirmed as urgent by user {}", complaintId, userId);
        } else if (!confirmed && alreadyVoted) {
            urgentVoteRepository.deleteByComplaintIdAndUserId(complaintId, userId);
            log.info("User {} withdrew urgent confirmation of complaint #{}", userId, complaintId);
        }

        long votes = urgentVoteRepository.countByComplaintId(complaintId);
        boolean mine = urgentVoteRepository.existsByComplaintIdAndUserId(complaintId, userId);
        return new UrgentStatusDto(complaint.isUrgent() || votes > 0, votes, mine);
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
