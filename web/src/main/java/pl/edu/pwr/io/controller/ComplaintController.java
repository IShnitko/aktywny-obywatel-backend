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
import pl.edu.pwr.io.common.ApiResponse;

import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/complaints")
@RequiredArgsConstructor
public class ComplaintController {

    private final ComplaintsService complaintService;
    private final FileUploadService fileUploadService;

    @PostMapping
    public ResponseEntity<ApiResponse<ComplaintResponseDto>> create(
            @RequestBody ComplaintRequestDto request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(complaintService.create(request)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ComplaintResponseDto>> getById(
            @PathVariable Long id) {

        return ResponseEntity.ok(ApiResponse.ok(complaintService.getById(id)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ComplaintResponseDto>>> getAll() {

        return ResponseEntity.ok(ApiResponse.ok(complaintService.getAll()));
    }

    @PostMapping("/{id}/attachments")
    public ResponseEntity<ApiResponse<FileAttachmentDto>> uploadAttachment(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {

        FileAttachmentDto result = fileUploadService.uploadAttachment(id, file);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(result));
    }

    @GetMapping("/{id}/attachments")
    public ResponseEntity<ApiResponse<List<FileAttachmentDto>>> getAttachments(
            @PathVariable Long id) {

        List<FileAttachmentDto> attachments = fileUploadService.getAttachmentsByComplaint(id);
        return ResponseEntity.ok(ApiResponse.ok(attachments));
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
    public ResponseEntity<ApiResponse<Void>> deleteAttachment(
            @PathVariable Long attachmentId) {

        fileUploadService.deleteAttachment(attachmentId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
