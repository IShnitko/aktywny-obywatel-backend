package pl.edu.pwr.io;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.RemoveObjectArgs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pl.edu.pwr.io.common.BusinessException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class FileUploadService {

    private final MinioClient minioClient;
    private final FileAttachmentRepository fileRepository;
    private final ComplaintRepository complaintRepository;

    @Value("${minio.bucket}")
    private String bucket;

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

        byte[] content;
        try {
            content = sanitizeImageMetadata(file);
        } catch (IOException e) {
            throw new BusinessException("Unable to process uploaded image", org.springframework.http.HttpStatus.BAD_REQUEST);
        }

        try {
            // Generate unique filename
            String uniqueFileName = UUID.randomUUID() + "_" + file.getOriginalFilename();
            String minioPath = "complaint-" + complaintId + "/" + uniqueFileName;

            // Upload to MinIO
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucket)
                            .object(minioPath)
                            .stream(new ByteArrayInputStream(content), content.length, -1)
                            .contentType(file.getContentType())
                            .build()
            );

            log.info("File uploaded to MinIO: {}", minioPath);

            // Save attachment record to database
            FileAttachment attachment = FileAttachment.create(
                    complaint,
                    file.getOriginalFilename(),
                    minioPath,
                    file.getContentType(),
                    (long) content.length
            );

            FileAttachment saved = fileRepository.save(attachment);
            log.info("File attachment record created: id={}, complaintId={}", saved.getId(), complaintId);

            return mapToDto(saved);

        } catch (Exception e) {
            log.error("File upload failed for complaint #{}: {}", complaintId, e.getMessage());
            throw new RuntimeException("File upload failed: " + e.getMessage(), e);
        }
    }

    private byte[] sanitizeImageMetadata(MultipartFile file) throws IOException {
        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("image/")) {
            return file.getBytes();
        }

        String format = switch (contentType.toLowerCase()) {
            case "image/jpeg", "image/jpg" -> "jpeg";
            case "image/png" -> "png";
            default -> throw new BusinessException(
                    "Unsupported image format", org.springframework.http.HttpStatus.BAD_REQUEST);
        };
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.getBytes()));
        if (image == null) {
            throw new BusinessException("Invalid image file", org.springframework.http.HttpStatus.BAD_REQUEST);
        }

        ByteArrayOutputStream sanitized = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, sanitized)) {
            throw new BusinessException("Unsupported image format", org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        return sanitized.toByteArray();
    }

    /**
     * Download file from MinIO by attachment ID
     */
    public InputStream downloadAttachment(Long attachmentId) {
        log.info("Downloading attachment: {}", attachmentId);

        FileAttachment attachment = fileRepository.findById(attachmentId)
                .orElseThrow(() -> BusinessException.notFound("Attachment not found: " + attachmentId));

        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(bucket)
                            .object(attachment.getMinioPath())
                            .build()
            );
        } catch (Exception e) {
            log.error("File download failed: {}", e.getMessage());
            throw new RuntimeException("File download failed: " + e.getMessage(), e);
        }
    }

    /**
     * Delete file from MinIO and database
     */
    public void deleteAttachment(Long attachmentId) {
        log.info("Deleting attachment: {}", attachmentId);

        FileAttachment attachment = fileRepository.findById(attachmentId)
                .orElseThrow(() -> BusinessException.notFound("Attachment not found: " + attachmentId));

        try {
            // Delete from MinIO
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(bucket)
                            .object(attachment.getMinioPath())
                            .build()
            );

            // Delete from database
            fileRepository.delete(attachment);
            log.info("Attachment deleted successfully");
        } catch (Exception e) {
            log.error("File deletion failed: {}", e.getMessage());
            throw new RuntimeException("File deletion failed: " + e.getMessage(), e);
        }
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
