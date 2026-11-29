package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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
    private final pl.edu.pwr.io.common.AuditService audit;
    private final pl.edu.pwr.io.controller.CurrentUserResolver currentUser;

    @GetMapping
    @Operation(summary = "Pobranie wszystkich zgłoszeń z danymi autorów (włącznie z archiwum retencji)")
    public ResponseEntity<PagedResponseDto<AdminComplaintResponseDto>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) ComplaintStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "desc") String sortOrder
    ) {
        Sort.Direction direction = "asc".equalsIgnoreCase(sortOrder) ? Sort.Direction.ASC : Sort.Direction.DESC;
        PagedResponseDto<ComplaintResponseDto> paged = complaintsService.getAll(status, search,
                PageRequest.of(page, size, Sort.by(direction, "createdAt")), true);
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

    @GetMapping("/export")
    @Operation(summary = "Eksport zgłoszeń do CSV (zawiera dane osobowe — audytowany, RODO)")
    public ResponseEntity<byte[]> exportToCsv(
            HttpServletRequest httpRequest,
            @RequestParam(required = false) ComplaintStatus status,
            @RequestParam(required = false) String search) {

        PagedResponseDto<ComplaintResponseDto> paged = complaintsService.getAll(status, search, PageRequest.of(0, 10000, Sort.by(Sort.Direction.DESC, "createdAt")), true);

        List<ComplaintResponseDto> filtered = paged.content();

        // Faza 4 (audyt/RODO): eksport CSV zawiera dane osobowe — każdy eksport jest rejestrowany.
        audit.record(pl.edu.pwr.io.common.AuditAction.COMPLAINTS_CSV_EXPORTED,
                currentUser.currentUserIdOrNull(), "ADMIN", "COMPLAINT",
                java.util.Map.of("rows", filtered.size(),
                        "statusFilter", String.valueOf(status)),
                pl.edu.pwr.io.common.AuditService.hashIp(httpRequest.getRemoteAddr()));

        StringBuilder csvBuilder = new StringBuilder();
        // Add UTF-8 BOM so Excel opens it correctly
        csvBuilder.append('\uFEFF');
        csvBuilder.append("ID;Tytuł;Opis;Kategoria;Status;Szerokość;Długość;Data utworzenia;Data aktualizacji;ID Użytkownika;Imię użytkownika;Nazwisko użytkownika;Email użytkownika;Miasto;Kod pocztowy;Ulica;Numer domu;Adres pełny\n");
        
        for (ComplaintResponseDto c : filtered) {
            UserProfileDto author = null;
            try {
                if (c.userId() != null) {
                    author = authService.getUserProfileById(c.userId());
                }
            } catch (Exception e) {
            }

            String title = c.title() != null ? c.title().replace("\"", "\"\"") : "";
            String description = c.description() != null ? c.description().replace("\"", "\"\"") : "";
            String category = c.category() != null ? c.category() : "";
            String stat = c.status() != null ? c.status().name() : "";
            String lat = c.address() != null ? String.valueOf(c.address().latitude()) : "";
            String lng = c.address() != null ? String.valueOf(c.address().longitude()) : "";
            String createdAt = c.createdAt() != null ? c.createdAt().toString() : "";
            String updatedAt = c.updatedAt() != null ? c.updatedAt().toString() : "";
            String userId = c.userId() != null ? String.valueOf(c.userId()) : "";
            
            String authorFirstName = author != null && author.firstName() != null ? author.firstName().replace("\"", "\"\"") : "";
            String authorLastName = author != null && author.lastName() != null ? author.lastName().replace("\"", "\"\"") : "";
            String authorEmail = author != null && author.email() != null ? author.email().replace("\"", "\"\"") : "";

            String city = c.address() != null && c.address().city() != null ? c.address().city().replace("\"", "\"\"") : "";
            String postalCode = c.address() != null && c.address().postalCode() != null ? c.address().postalCode() : "";
            String street = c.address() != null && c.address().street() != null ? c.address().street().replace("\"", "\"\"") : "";
            String houseNumber = c.address() != null && c.address().houseNumber() != null ? c.address().houseNumber() : "";
            String displayName = c.address() != null && c.address().displayName() != null ? c.address().displayName().replace("\"", "\"\"") : "";

            csvBuilder.append(String.format("%d;\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\"\n",
                    c.id(), title, description, category, stat, lat, lng, createdAt, updatedAt, userId, authorFirstName, authorLastName, authorEmail, city, postalCode, street, houseNumber, displayName));
        }

        byte[] csvBytes = csvBuilder.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);

        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.parseMediaType("text/csv"));
        headers.setContentDispositionFormData("attachment", "zgloszenia.csv");
        headers.setCacheControl("must-revalidate, post-check=0, pre-check=0");

        return new ResponseEntity<>(csvBytes, headers, org.springframework.http.HttpStatus.OK);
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
        
        ComplaintUpdateDto updateDto = new ComplaintUpdateDto(null, null, null, request.status(), request.comment(), null);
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
