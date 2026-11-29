package pl.edu.pwr.io;

import java.util.Optional;
import java.util.Set;

/**
 * Wykrywanie rzeczywistego typu pliku po bajtach magicznych (Faza 2).
 * Content-Type i rozszerzenie z żądania NIE są zaufane – deklarowany typ musi
 * się zgadzać z wykrytym, w przeciwnym razie upload jest odrzucany.
 */
public final class MimeSniffer {

    /** Typy dopuszczone w załącznikach zgłoszeń: obrazy (rekodowane, EXIF strip) + PDF. */
    public static final Set<String> ALLOWED = Set.of(
            "image/jpeg", "image/png", "image/gif", "application/pdf");

    private MimeSniffer() {
    }

    public static Optional<String> detect(byte[] data) {
        if (data == null || data.length < 12) {
            return Optional.empty();
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return Optional.of("image/jpeg");
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            return Optional.of("image/png");
        }
        // GIF87a / GIF89a
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8'
                && (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
            return Optional.of("image/gif");
        }
        // PDF: %PDF-
        if (data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F' && data[4] == '-') {
            return Optional.of("application/pdf");
        }
        // WEBP: RIFF....WEBP (nieparzysty znacznik – wykrywany, ale nie w ALLOWED,
        // bo ImageIO bez wtyczki nie potrafi go zrekodować – EXIF strip niemożliwy)
        if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return Optional.of("image/webp");
        }
        return Optional.empty();
    }

    /** Czy wykryty typ jest dopuszczony do uploadu. */
    public static boolean isAllowed(String detectedMime) {
        return detectedMime != null && ALLOWED.contains(detectedMime);
    }

    /** Zgodność typu deklarowanego (Content-Type żądania) z wykrytym. */
    public static boolean matchesDeclaration(String detected, String declared) {
        if (declared == null || declared.isBlank() || "application/octet-stream".equalsIgnoreCase(declared)) {
            return true; // przeglądarka nie zadeklarowała sensownego typu
        }
        return detected.equalsIgnoreCase(declared.trim().split(";")[0]);
    }
}
