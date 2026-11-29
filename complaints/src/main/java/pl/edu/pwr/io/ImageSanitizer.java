package pl.edu.pwr.io;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import pl.edu.pwr.io.common.BusinessException;

import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Wymuszona, serwerowa dekontaminacja obrazów (Faza 2): pełny dekodowanie do
 * BufferedImage i ponowne kodowanie USUWA CAŁĄ metadaną pliku – EXIF, GPS,
 * komentarze, miniatury, dane producenta. Obraz zapisany w AttachmentStorage
 * nie zawiera żadnych danych z oryginalnego aparatu/smartfona.
 *
 * Wykrycie rozmiaru po dekodowaniu chroni też przed „decompression bomb”
 * (nagłówek deklaruje 10 MB, piksele > 12 000 px → odrzucenie).
 */
@Slf4j
public final class ImageSanitizer {

    private static final int MAX_DIMENSION_PX = 12_000;

    private ImageSanitizer() {
    }

    /**
     * Zwraca zrekodowaną zawartość obrazu (JPEG/PNG/GIF) lub oryginał
     * dla typów bez dezynfekcji (PDF). Rzuca BusinessException przy błędzie
     * dekodowania lub zbyt dużych wymiarach.
     */
    public static byte[] sanitize(String detectedMime, byte[] bytes) {
        if (!detectedMime.startsWith("image/")) {
            return bytes; // PDF i inne typy niedobrazowe bez zmian
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new BusinessException("Nie udało się zdekodować obrazu – plik odrzucony",
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
            if (image.getWidth() > MAX_DIMENSION_PX || image.getHeight() > MAX_DIMENSION_PX) {
                throw new BusinessException("Obraz przekracza maksymalne wymiary " + MAX_DIMENSION_PX + " px",
                        HttpStatus.PAYLOAD_TOO_LARGE);
            }
            return switch (detectedMime) {
                case "image/jpeg" -> encode(image, "jpg", 0.9f);
                case "image/png" -> encode(image, "png", null);
                case "image/gif" -> encode(image, "gif", null);
                default -> throw new BusinessException(
                        "Typ obrazu " + detectedMime + " nie jest obsługiwany (EXIF strip niemożliwy)",
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            };
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.error("Dekontaminacja obrazu nie udała się: {}", e.getMessage());
            throw new BusinessException("Obraz nie mógł zostać bezpiecznie przetworzony",
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
    }

    /** Ponowne kodowanie przez ImageIO – writer NIE przenosi metadanych źródła. */
    private static byte[] encode(BufferedImage image, String format, Float quality) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format);
        if (!writers.hasNext()) {
            throw new BusinessException("Brak kodera obrazu: " + format, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (quality != null && param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new javax.imageio.IIOImage(image, null, null), param);
            stream.flush();
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
