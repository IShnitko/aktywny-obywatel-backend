package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MimeSniffer – wykrywanie rzeczywistego typu po magicznych bajtach")
class MimeSnifferTest {

    /** Minimalny poprawny JPEG (SOI + JFIF APP0). */
    private static final byte[] JPEG = Base64.getDecoder().decode(
            "/9j/4AAQSkZJRgABAQEAYABgAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0a" +
                    "HBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAQAAAAAAAAAAAAAAAAAAAAX/xAAUEAEAAAAAAAAAAAAAAAAAAAAA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/EABQRAQAAAAAAAAAAAAAAAAAAAAD/2gAMAwEAAhEDEQA/AKgA/9k=");

    /** Nagłówek PNG (8-bajtowy podpis + chunk IHDR). */
    private static final byte[] PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};

    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    @Test
    @DisplayName("JPEG rozpoznany po FF D8 FF")
    void detectsJpeg() {
        assertEquals("image/jpeg", MimeSniffer.detect(JPEG).orElseThrow());
    }

    @Test
    @DisplayName("PNG rozpoznany po podpisie 89 50 4E 47")
    void detectsPng() {
        assertEquals("image/png", MimeSniffer.detect(PNG).orElseThrow());
    }

    @Test
    @DisplayName("PDF rozpoznany po %PDF-")
    void detectsPdf() {
        assertEquals("application/pdf", MimeSniffer.detect(PDF).orElseThrow());
    }

    @Test
    @DisplayName("Plik z fałszywym rozszerzeniem jpg, ale treścią PDF → application/pdf")
    void extensionDoesNotLie() {
        assertEquals("application/pdf", MimeSniffer.detect(PDF).orElseThrow());
        assertTrue(MimeSniffer.matchesDeclaration("application/pdf", "image/jpeg") == false);
    }

    @Test
    @DisplayName("WEBP wykryty, ale poza whitelistą (brak rekodowania = brak EXIF strip)")
    void webpDetectedButNotAllowed() {
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        assertEquals("image/webp", MimeSniffer.detect(webp).orElseThrow());
        assertFalse(MimeSniffer.isAllowed("image/webp"));
    }

    @Test
    @DisplayName("Pliki tekstowe / krótkie dane → brak rozpoznania")
    void unknownTypeRejected() {
        assertTrue(MimeSniffer.detect("plain text not an image".getBytes()).isEmpty());
        assertTrue(MimeSniffer.detect(new byte[]{1, 2, 3}).isEmpty());
        assertFalse(MimeSniffer.isAllowed(null));
    }

    @Test
    @DisplayName("Dopasowanie deklaracji: application/octet-stream i brak deklaracji są tolerowane")
    void declarationMatching() {
        assertTrue(MimeSniffer.matchesDeclaration("image/png", null));
        assertTrue(MimeSniffer.matchesDeclaration("image/png", "application/octet-stream"));
        assertTrue(MimeSniffer.matchesDeclaration("image/png", "image/png"));
        assertFalse(MimeSniffer.matchesDeclaration("image/png", "image/jpeg"));
    }
}
