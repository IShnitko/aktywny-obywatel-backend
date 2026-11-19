package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pl.edu.pwr.io.common.BusinessException;

import pl.edu.pwr.io.storage.AttachmentStorage;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class FileUploadService {

    private final AttachmentStorage storage;
    private final FileAttachmentRepository fileRepository;
    private final ComplaintRepository complaintRepository;

    /**
     * Upload file to MinIO and associate with complaint
     */
    public FileAttachmentDto uploadAttachment(Long complaintId, MultipartFile file) {
        log.info("Starting file upload for complaint #{}", complaintId);

        // Validate complaint exists
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> BusinessException.notFound("Complaint not found: " + complaintId));

        // Validate file
        if (file == null || file.isEmpty()) {
            throw new BusinessException("File cannot be empty", org.springframework.http.HttpStatus.BAD_REQUEST);
        }

        if (file.getSize() > 10_485_760) { // 10 MB
            throw new BusinessException("File size exceeds 10 MB limit", org.springframework.http.HttpStatus.BAD_REQUEST);
        }

        try {
            // Generate unique filename
            String uniqueFileName = UUID.randomUUID() + "_" + file.getOriginalFilename();
            String minioPath = "complaint-" + complaintId + "/" + uniqueFileName;

            // Upload przez port magazynu (MinIO lub lokalny dysk – adapter)
            storage.store(minioPath, file.getInputStream(), file.getSize(), file.getContentType());

            log.info("File uploaded: {}", minioPath);

            // Save attachment record to database
            FileAttachment attachment = FileAttachment.create(
                    complaint,
                    file.getOriginalFilename(),
                    minioPath,
                    file.getContentType(),
                    file.getSize()
            );

            FileAttachment saved = fileRepository.save(attachment);
            log.info("File attachment record created: id={}, complaintId={}", saved.getId(), complaintId);

            return mapToDto(saved);

        } catch (Exception e) {
            log.error("File upload failed for complaint #{}: {}", complaintId, e.getMessage());
            throw new RuntimeException("File upload failed: " + e.getMessage(), e);
        }
    }

    /**
     * Download file from storage by attachment ID
     */
    public InputStream downloadAttachment(Long attachmentId) {
        log.info("Downloading attachment: {}", attachmentId);

        FileAttachment attachment = fileRepository.findById(attachmentId)
                .orElseThrow(() -> BusinessException.notFound("Attachment not found: " + attachmentId));

        return storage.fetch(attachment.getMinioPath());
    }

    /**
     * Delete file from MinIO and database
     */
    public void deleteAttachment(Long attachmentId) {
        log.info("Deleting attachment: {}", attachmentId);

        FileAttachment attachment = fileRepository.findById(attachmentId)
                .orElseThrow(() -> BusinessException.notFound("Attachment not found: " + attachmentId));

        // Delete from storage (adapter) and database
        storage.remove(attachment.getMinioPath());
        fileRepository.delete(attachment);
        log.info("Attachment deleted successfully");
    }

    /**
     * Get all attachments for a complaint
     */
    public List<FileAttachmentDto> getAttachmentsByComplaint(Long complaintId) {
        log.info("Fetching attachments for complaint #{}", complaintId);

        return fileRepository.findByComplaintId(complaintId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    private FileAttachmentDto mapToDto(FileAttachment attachment) {
        return new FileAttachmentDto(
                attachment.getId(),
                attachment.getFileName(),
                attachment.getMinioPath(),
                attachment.getContentType(),
                attachment.getFileSize(),
                attachment.getUploadedAt().toString()
        );
    }
}

