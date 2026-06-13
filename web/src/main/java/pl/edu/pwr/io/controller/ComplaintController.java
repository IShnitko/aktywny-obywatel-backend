package pl.edu.pwr.io.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import pl.edu.pwr.io.*;

import jakarta.validation.Valid;
import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/complaints")
@RequiredArgsConstructor
public class ComplaintController {

    private final ComplaintsService complaintService;
    private final FileUploadService fileUploadService;

    @PostMapping
    public ResponseEntity<ComplaintResponseDto> create(
            @Valid @RequestBody ComplaintRequestDto request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(complaintService.create(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ComplaintResponseDto> getById(
            @PathVariable Long id) {

        return ResponseEntity.ok(complaintService.getById(id));
    }

    @GetMapping
    public ResponseEntity<List<ComplaintResponseDto>> getAll() {

        return ResponseEntity.ok(complaintService.getAll());
    }

    @PostMapping("/{id}/attachments")
    public ResponseEntity<FileAttachmentDto> uploadAttachment(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {

        FileAttachmentDto result = fileUploadService.uploadAttachment(id, file);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(result);
    }

    @GetMapping("/{id}/attachments")
    public ResponseEntity<List<FileAttachmentDto>> getAttachments(
            @PathVariable Long id) {

        List<FileAttachmentDto> attachments = fileUploadService.getAttachmentsByComplaint(id);
        return ResponseEntity.ok(attachments);
    }

    @GetMapping("/attachments/{attachmentId}/download")
    public ResponseEntity<InputStreamResource> downloadAttachment(
            @PathVariable Long attachmentId) {

        InputStream stream = fileUploadService.downloadAttachment(attachmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"file\"")
                .body(new InputStreamResource(stream));
    }

    @DeleteMapping("/attachments/{attachmentId}")
    public ResponseEntity<Void> deleteAttachment(
            @PathVariable Long attachmentId) {

        fileUploadService.deleteAttachment(attachmentId);
        return ResponseEntity.ok().build();
    }
}
