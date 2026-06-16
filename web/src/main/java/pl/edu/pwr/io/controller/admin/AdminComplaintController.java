package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.AuthService;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintStatus;
import pl.edu.pwr.io.ComplaintUpdateDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.UserProfileDto;
import pl.edu.pwr.io.FileUploadService;
import pl.edu.pwr.io.PagedResponseDto;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin/complaints")
@RequiredArgsConstructor
@Tag(name = "Zgłoszenia - Panel Administratora", description = "Zarządzanie zgłoszeniami przez administratora")
@SecurityRequirement(name = "bearerAuth")
public class AdminComplaintController {

    private final ComplaintsService complaintsService;
    private final AuthService authService;
    private final FileUploadService fileUploadService;

    @GetMapping
    @Operation(summary = "Pobranie wszystkich zgłoszeń z danymi autorów")
    public ResponseEntity<PagedResponseDto<AdminComplaintResponseDto>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        PagedResponseDto<ComplaintResponseDto> paged = complaintsService.getAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        List<AdminComplaintResponseDto> result = paged.content().stream().map(complaint -> {
            UserProfileDto author = null;
            try {
                if (complaint.userId() != null) {
                    author = authService.getUserProfileById(complaint.userId());
                }
            } catch (Exception e) {
            }
            return new AdminComplaintResponseDto(complaint, author);
        }).collect(Collectors.toList());

        return ResponseEntity.ok(new PagedResponseDto<>(result, paged.pageNumber(), paged.pageSize(), paged.totalElements(), paged.totalPages()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Pobranie zgłoszenia po ID z danymi autora")
    public ResponseEntity<AdminComplaintResponseDto> getById(@PathVariable Long id) {
        ComplaintResponseDto complaint = complaintsService.getById(id);
        UserProfileDto author = null;
        try {
            if (complaint.userId() != null) {
                author = authService.getUserProfileById(complaint.userId());
            }
        } catch (Exception e) {
        }
        return ResponseEntity.ok(new AdminComplaintResponseDto(complaint, author));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Usunięcie zgłoszenia")
    public ResponseEntity<Void> deleteComplaint(@PathVariable Long id) {
        // delete attachments if any
        try {
            fileUploadService.getAttachmentsByComplaint(id).forEach(att -> fileUploadService.deleteAttachment(att.id()));
        } catch (Exception e) {
            // ignore if none found
        }
        complaintsService.deleteComplaint(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edycja zgłoszenia (tytuł, opis, kategoria, status)")
    public ResponseEntity<AdminComplaintResponseDto> updateComplaint(
            @PathVariable Long id, 
            @RequestBody ComplaintUpdateDto request) {
        
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        String adminEmail = (auth != null && auth.getName() != null) ? auth.getName() : "ADMIN";
        
        ComplaintResponseDto updated = complaintsService.updateComplaint(id, request, adminEmail, null);
        UserProfileDto author = null;
        try {
            if (updated.userId() != null) {
                author = authService.getUserProfileById(updated.userId());
            }
        } catch (Exception e) {
        }
        
        return ResponseEntity.ok(new AdminComplaintResponseDto(updated, author));
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Szybka aktualizacja statusu zgłoszenia")
    public ResponseEntity<AdminComplaintResponseDto> updateComplaintStatus(
            @PathVariable Long id, 
            @RequestBody StatusUpdateRequest request) {
        
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        String adminEmail = (auth != null && auth.getName() != null) ? auth.getName() : "ADMIN";
        
        ComplaintUpdateDto updateDto = new ComplaintUpdateDto(null, null, null, request.status(), request.comment());
        ComplaintResponseDto updated = complaintsService.updateComplaint(id, updateDto, adminEmail, null); // we'll update service soon
        UserProfileDto author = null;
        try {
            if (updated.userId() != null) {
                author = authService.getUserProfileById(updated.userId());
            }
        } catch (Exception e) {
        }
        
        return ResponseEntity.ok(new AdminComplaintResponseDto(updated, author));
    }

    public record StatusUpdateRequest(ComplaintStatus status, String comment) {}
}
