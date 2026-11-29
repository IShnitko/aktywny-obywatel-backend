package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ImageSanitizer – wymuszony EXIF/GPS strip przez rekodowanie")
class ImageSanitizerTest {

    /** Wygenerowanie poprawnego PNG z metadanymi tEXt (symulacja GPS/opisów). */
    private static byte[] pngWithMetadata() throws IOException {
        BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 4, 4);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        byte[] clean = out.toByteArray();

        // Poprawny chunk tEXt: keyword "GPS" + \0 + wartość, CRC32(type+payload),
        // wstawiony PRZED IEND – plik pozostaje w pełni poprawnym PNG z metadanymi.
        byte[] payload = "GPS\0 51.1,17.0".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream chunk = new ByteArrayOutputStream();
        chunk.write("tEXt".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        chunk.write(payload);
        byte[] typeAndPayload = chunk.toByteArray();

        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(typeAndPayload);
        long crcValue = crc.getValue();

        ByteArrayOutputStream result = new ByteArrayOutputStream();
        result.write(Arrays.copyOfRange(clean, 0, clean.length - 12)); // bez IEND
        result.write((payload.length >>> 24) & 0xFF);
        result.write((payload.length >>> 16) & 0xFF);
        result.write((payload.length >>> 8) & 0xFF);
        result.write(payload.length & 0xFF);
        result.write(typeAndPayload);
        result.write((int) (crcValue >>> 24) & 0xFF);
        result.write((int) (crcValue >>> 16) & 0xFF);
        result.write((int) (crcValue >>> 8) & 0xFF);
        result.write((int) crcValue & 0xFF);
        result.write(Arrays.copyOfRange(clean, clean.length - 12, clean.length)); // IEND
        return result.toByteArray();
    }

    @Test
    @DisplayName("PNG: rekodowanie usuwa wstrzyknięte metadane, zachowuje piksele")
    void pngRecodeStripsMetadata() throws IOException {
        byte[] input = pngWithMetadata();
        String inputText = new String(input);
        assertTrue(inputText.contains("GPS"), "chunk tEXt z GPS musi być w wejściu");
        assertTrue(inputText.contains("51.1,17.0"));

        byte[] output = ImageSanitizer.sanitize("image/png", input);

        assertFalse(new String(output).contains("51.1,17.0"),
                "metadane z GPS muszą być usunięte przez rekodowanie");
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(output));
        assertNotNull(decoded);
        assertEquals(4, decoded.getWidth());
        assertEquals(4, decoded.getHeight());
    }

    @Test
    @DisplayName("PDF przechodzi bez zmian (nie jest obrazem)")
    void pdfUntouched() {
        byte[] pdf = "%PDF-1.4 fake".getBytes();
        assertSame(pdf, ImageSanitizer.sanitize("application/pdf", pdf));
    }

    @Test
    @DisplayName("Uszkodzony obraz → BusinessException (nie po cichu zapisany)")
    void brokenImageRejected() {
        byte[] broken = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4, 5, 6};
        assertThrows(pl.edu.pwr.io.common.BusinessException.class,
                () -> ImageSanitizer.sanitize("image/png", broken));
    }
}
