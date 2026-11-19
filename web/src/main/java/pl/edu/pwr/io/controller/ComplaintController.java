package pl.edu.pwr.io.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import pl.edu.pwr.io.*;

import jakarta.validation.Valid;
import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/complaints")
@RequiredArgsConstructor
@Tag(name = "Zgłoszenia", description = "Zarządzanie zgłoszeniami obywatelskimi")
@SecurityRequirement(name = "bearerAuth")
public class ComplaintController {

    private final ComplaintsService complaintService;
    private final FileUploadService fileUploadService;
    private final CategoryService categoryService;
    private final pl.edu.pwr.io.controller.CurrentUserResolver currentUser;

    @GetMapping("/categories")
    @Operation(summary = "Lista kategorii zgłoszeń wraz z tematami i mailami")
    public ResponseEntity<List<CategoryDto>> getCategories() {
        return ResponseEntity.ok(categoryService.getAll());
    }

    @GetMapping("/popular-topics")
    @Operation(summary = "Pobranie najczęstszych tematów zgłoszeń")
    public ResponseEntity<List<String>> getPopularTopics(
            @RequestParam(defaultValue = "5") int limit) {
        return ResponseEntity.ok(complaintService.getPopularTopics(limit));
    }

    @PostMapping
    @Operation(
            summary = "Utworzenie nowego zgłoszenia",
            description = "Tworzy nowe zgłoszenie z adresem OSM i przypisuje do użytkownika",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Zgłoszenie utworzone pomyślnie"),
                    @ApiResponse(responseCode = "400", description = "Błąd walidacji danych wejściowych")
            }
    )
    public ResponseEntity<ComplaintResponseDto> create(
            @Valid @RequestBody ComplaintRequestDto request) {

        // Autor zgłoszenia pochodzi wyłącznie z tokenu JWT – nigdy z ciała żądania (OWASP A01)
        ComplaintRequestDto authorized = request.withUserId(currentUser.requireUserId());
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(complaintService.create(authorized));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Pobranie zgłoszenia po ID",
            description = "Zwraca szczegóły zgłoszenia na podstawie jego identyfikatora"
    )
    public ResponseEntity<ComplaintResponseDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(complaintService.getById(id));
    }

    @GetMapping("/my")
    @Operation(
            summary = "Pobranie własnych zgłoszeń użytkownika",
            description = "Zwraca zgłoszenia zalogowanego użytkownika"
    )
    public ResponseEntity<PagedResponseDto<ComplaintResponseDto>> getMyReports(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long userId = currentUser.requireUserId();
        return ResponseEntity.ok(complaintService.getMyReports(userId, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @GetMapping
    @Operation(
            summary = "Pobranie stronicowanych zgłoszeń",
            description = "Zwraca listę wszystkich zgłoszeń w systemie"
    )
    public ResponseEntity<PagedResponseDto<ComplaintResponseDto>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(complaintService.getAll(null, null, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @GetMapping("/map")
    @Operation(
            summary = "Pobranie zgłoszeń dla widoku mapy (Bounding Box)",
            description = "Zwraca zgłoszenia w danym obszarze"
    )
    public ResponseEntity<List<ComplaintResponseDto>> getMapReports(
            @RequestParam Double minLat,
            @RequestParam Double maxLat,
            @RequestParam Double minLng,
            @RequestParam Double maxLng
    ) {
        return ResponseEntity.ok(complaintService.getMapReports(minLat, maxLat, minLng, maxLng));
    }

    @PostMapping("/{id}/views")
    @Operation(
            summary = "Inkrementacja licznika wyświetleń",
            description = "Zwiększa licznik wyświetleń zgłoszenia o 1",
            responses = {
                    @ApiResponse(responseCode = "204", description = "Licznik zwiększony"),
                    @ApiResponse(responseCode = "404", description = "Zgłoszenie nie istnieje")
            }
    )
    public ResponseEntity<Void> incrementViewCount(
            @Parameter(description = "ID zgłoszenia", example = "1")
            @PathVariable Long id) {
        complaintService.incrementViewCount(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/urgent")
    @Operation(
            summary = "Potwierdzenie pilności zgłoszenia przez mieszkańca",
            description = "Przełącza potwierdzenie pilności („Potwierdzam, że to pilne”). " +
                    "Pierwsze potwierdzenie oznacza zgłoszenie jako pilne i podnosi je w listach.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Zaktualizowany stan pilności"),
                    @ApiResponse(responseCode = "401", description = "Operacja wymaga zalogowania"),
                    @ApiResponse(responseCode = "404", description = "Zgłoszenie nie istnieje")
            }
    )
    public ResponseEntity<UrgentStatusDto> confirmUrgent(
            @Parameter(description = "ID zgłoszenia", example = "1")
            @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, Boolean> body) {
        boolean confirmed = body == null || body.getOrDefault("confirmed", Boolean.TRUE);
        return ResponseEntity.ok(complaintService.setUrgentConfirmation(
                id, currentUser.requireUserId(), confirmed));
    }

    @PostMapping("/{id}/attachments")
    @Operation(
            summary = "Przesłanie załącznika do zgłoszenia",
            description = "Przesyła plik (zdjęcie, dokument) i przypisuje go do zgłoszenia. Plik jest zapisywany w MinIO",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Załącznik przesłany pomyślnie"),
                    @ApiResponse(responseCode = "404", description = "Zgłoszenie nie istnieje")
            }
    )
    public ResponseEntity<FileAttachmentDto> uploadAttachment(
            @Parameter(description = "ID zgłoszenia", example = "1")
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {

        FileAttachmentDto result = fileUploadService.uploadAttachment(id, file);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(result);
    }

    @GetMapping("/{id}/attachments")
    @Operation(
            summary = "Lista załączników zgłoszenia",
            description = "Zwraca listę wszystkich załączników przypisanych do danego zgłoszenia"
    )
    public ResponseEntity<List<FileAttachmentDto>> getAttachments(
            @Parameter(description = "ID zgłoszenia", example = "1")
            @PathVariable Long id) {

        List<FileAttachmentDto> attachments = fileUploadService.getAttachmentsByComplaint(id);
        return ResponseEntity.ok(attachments);
    }

    @GetMapping("/attachments/{attachmentId}/download")
    @Operation(
            summary = "Pobranie pliku załącznika",
            description = "Pobiera plik binarny załącznika z MinIO"
    )
    public ResponseEntity<InputStreamResource> downloadAttachment(
            @Parameter(description = "ID załącznika", example = "1")
            @PathVariable Long attachmentId) {

        InputStream stream = fileUploadService.downloadAttachment(attachmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"file\"")
                .body(new InputStreamResource(stream));
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @Operation(
            summary = "Usunięcie załącznika",
            description = "Usuwa załącznik z bazy danych i z MinIO",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Załącznik usunięty pomyślnie"),
                    @ApiResponse(responseCode = "404", description = "Załącznik nie istnieje")
            }
    )
    public ResponseEntity<Void> deleteAttachment(
            @Parameter(description = "ID załącznika", example = "1")
            @PathVariable Long attachmentId) {

        fileUploadService.deleteAttachment(attachmentId);
        return ResponseEntity.ok().build();
    }
}
