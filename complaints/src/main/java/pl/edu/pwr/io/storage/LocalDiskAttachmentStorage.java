package pl.edu.pwr.io.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Adapter magazynu na lokalnym dysku – środowisko deweloperskie, gdy MinIO
 * jest niedostępne (izolacja awarii zewnętrznych serwisów, WNF-48). Pliki
 * przechowywane w katalogu wskazanym przez storage.local.dir.
 */
@Service
@Slf4j
@ConditionalOnProperty(name = "minio.enabled", havingValue = "false")
public class LocalDiskAttachmentStorage implements AttachmentStorage {

    private final Path baseDir;

    public LocalDiskAttachmentStorage(@Value("${storage.local.dir:data/attachments}") String dir) {
        this.baseDir = Path.of(dir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(baseDir);
            log.info("Magazyn załączników: lokalny dysk ({})", baseDir);
        } catch (Exception e) {
            throw new IllegalStateException("Nie można utworzyć katalogu magazynu: " + baseDir, e);
        }
    }

    @Override
    public void store(String objectKey, InputStream content, long size, String contentType) {
        Path target = resolveSafe(objectKey);
        try (content) {
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            throw new IllegalStateException("Local disk upload failed: " + e.getMessage(), e);
        }
    }

    @Override
    public InputStream fetch(String objectKey) {
        Path target = resolveSafe(objectKey);
        try {
            return Files.newInputStream(target);
        } catch (Exception e) {
            throw new IllegalStateException("Local disk download failed: " + e.getMessage(), e);
        }
    }

    @Override
    public void remove(String objectKey) {
        try {
            Files.deleteIfExists(resolveSafe(objectKey));
        } catch (Exception e) {
            log.warn("Local disk remove failed for {}: {}", objectKey, e.getMessage());
        }
    }

    /** Ochrona przed path traversal: klucz musi wskazywać plik wewnątrz katalogu bazowego. */
    private Path resolveSafe(String objectKey) {
        Path resolved = baseDir.resolve(objectKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new IllegalArgumentException("Nieprawidłowy klucz obiektu");
        }
        return resolved;
    }
}
