package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pl.edu.pwr.io.common.BusinessException;

import pl.edu.pwr.io.storage.AttachmentStorage;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Upload załączników zgłoszeń (Faza 2 – bezpieczeństwo plików):
 *  1. wykrycie RZECZYWISTEGO typu po magicznych bajtach (Content-Type z żądania
 *     nie jest zaufany; deklaracja musi zgadzać się z wykrytym typem);
 *  2. whitelist typów (JPEG/PNG/GIF/PDF) – WEBP odrzucony (rekodowanie bez
 *     wtyczki niemożliwe → nie da się zagwarantować EXIF strip);
 *  3. obowiązkowa dekontaminacja obrazów (EXIF/GPS strip przez rekodowanie);
 *  4. skan antywirusowy (port MalwareScanner; fail-closed dla ClamAV);
 *  dopiero potem plik trafia do AttachmentStorage.
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class FileUploadService {

    private final AttachmentStorage storage;
    private final FileAttachmentRepository fileRepository;
    private final ComplaintRepository complaintRepository;
    private final MalwareScanner malwareScanner;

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
            byte[] bytes = file.getBytes();

            // 1) Rzeczywisty typ pliku po magicznych bajtach (nie ufamy Content-Type)
            Optional<String> detected = MimeSniffer.detect(bytes);
            if (detected.isEmpty()) {
                throw new BusinessException("Nieznany typ pliku – odrzucono upload",
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
            String contentType = detected.get();
            if (!MimeSniffer.isAllowed(contentType)) {
                throw new BusinessException(
                        "Typ pliku " + contentType + " nie jest dozwolony (dozwolone: JPEG, PNG, GIF, PDF)",
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
            // 2) Deklarowany Content-Type musi zgadzać się z wykrytym (podmiana rozszerzenia → 400)
            if (!MimeSniffer.matchesDeclaration(contentType, file.getContentType())) {
                throw new BusinessException("Zadeklarowany typ pliku nie zgadza się z zawartością",
                        HttpStatus.BAD_REQUEST);
            }

            // 3) Wymuszone usuwanie EXIF/GPS ze wszystkich obrazów (zgłoszenia i raporty)
            bytes = ImageSanitizer.sanitize(contentType, bytes);
            log.info("Attachment sanitized: type={}, size={}", contentType, bytes.length);

            // 4) Skan antywirusowy (fail-closed w prod)
            MalwareScanner.ScanResult scan = malwareScanner.scan(file.getOriginalFilename(), bytes);
            if (!scan.clean()) {
                log.warn("Malware detected in attachment for complaint #{}: {}", complaintId, scan.detail());
                throw new BusinessException("Plik nie przeszedł skanowania bezpieczeństwa",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }

            // Generate unique filename (bez oryginalnej nazwy – sanitize path/UUID)
            String uniqueFileName = UUID.randomUUID() + "_" + sanitizeFileName(file.getOriginalFilename());
            String minioPath = "complaint-" + complaintId + "/" + uniqueFileName;

            // Upload zdekontaminowanej zawartości przez port magazynu (MinIO lub lokalny dysk)
            try (InputStream in = new java.io.ByteArrayInputStream(bytes)) {
                storage.store(minioPath, in, (long) bytes.length, contentType);
            }

            log.info("File uploaded: {}", minioPath);

            // Save attachment record to database
            FileAttachment attachment = FileAttachment.create(
                    complaint,
                    sanitizeFileName(file.getOriginalFilename()),
                    minioPath,
                    contentType,
                    (long) bytes.length
            );

            FileAttachment saved = fileRepository.save(attachment);
            log.info("File attachment record created: id={}, complaintId={}", saved.getId(), complaintId);

            return mapToDto(saved);

        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("File upload failed for complaint #{}: {}", complaintId, e.getMessage());
            throw new RuntimeException("File upload failed: " + e.getMessage(), e);
        }
    }

    /** Ogranicza nazwę oryginalną do bezpiecznych znaków (nie trafia do ścieżki). */
    private static String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) {
            return "plik";
        }
        String clean = original.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
        return clean.isEmpty() ? "plik" : clean;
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
