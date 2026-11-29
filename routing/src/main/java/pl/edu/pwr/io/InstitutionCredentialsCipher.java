package pl.edu.pwr.io;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.common.BusinessException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Szyfrowanie danych uwierzytelniających wychodzących instytucji (Faza 2):
 * AES-256-GCM, klucz z env (security.credentials.keys.v{n}), format wartości
 * w bazie: „v{keyVersion}:{iv}:{ciphertext}” (base64url). Wersja klucza jest
 * częścią wartości – rotacja kluczy nie wymaga migracji danych, tylko
 * dodania security.credentials.keys.v{n+1} i przepisania rekordów.
 *
 * Klucz: 32 bajty (256 bitów) zakodowane Base64. IV losowy 12 bajtów na każde
 * szyfrowanie, tag uwierzytelniający 128 bitów.
 *
 * Sekret NIGDY nie wraca do DTO ani logów – odszyfrowanie tylko na chwilę
 * wstawienia nagłówka X-Api-Key żądania PUSH.
 */
@Component
public class InstitutionCredentialsCipher {

    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final org.springframework.core.env.Environment environment;
    private final int activeKeyVersion;
    private final SecureRandom random = new SecureRandom();

    public InstitutionCredentialsCipher(
            org.springframework.core.env.Environment environment,
            @Value("${security.credentials.active-key-version:1}") int activeKeyVersion) {
        this.environment = environment;
        this.activeKeyVersion = activeKeyVersion;
    }

    /** Szyfrowanie sektoru instytucji kluczem aktywnym (security.credentials.active-key-version). */
    public String encrypt(String plaintext) {
        return encrypt(plaintext, activeKeyVersion);
    }

    /** Szyfrowanie konkretną wersją klucza (przy przepisywaniu rekordów po rotacji). */
    public String encrypt(String plaintext, int keyVersion) {
        SecretKeySpec key = loadKey(keyVersion);
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            return "v" + keyVersion + ":"
                    + encoder.encodeToString(iv) + ":"
                    + encoder.encodeToString(ciphertext);
        } catch (Exception e) {
            // Bez wycieku treści w log
            throw new BusinessException("Nie udało się zaszyfrować danych uwierzytelniających",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /** Odszyfrowanie wartości z bazy (format v{n}:{iv}:{ciphertext}). */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            throw new BusinessException("Brak zaszyfrowanych danych uwierzytelniających",
                    HttpStatus.NOT_FOUND);
        }
        String[] parts = stored.split(":");
        if (parts.length != 3 || !parts[0].matches("v\\d+")) {
            throw new BusinessException("Uszkodzony format danych uwierzytelniających",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
        int keyVersion = Integer.parseInt(parts[0].substring(1));
        SecretKeySpec key = loadKey(keyVersion);
        try {
            Base64.Decoder decoder = Base64.getUrlDecoder();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(GCM_TAG_BITS, decoder.decode(parts[1])));
            byte[] plaintext = cipher.doFinal(decoder.decode(parts[2]));
            return new String(plaintext, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new BusinessException("Nie udało się odszyfrować danych uwierzytelniających "
                    + "(klucz v" + keyVersion + " niedostępny lub zmieniony)",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private SecretKeySpec loadKey(int keyVersion) {
        String encoded = environment.getProperty("security.credentials.keys.v" + keyVersion);
        if (encoded == null || encoded.isBlank()) {
            // Fail-fast: sektor nie może zostać zapisany bez klucza (brak wartości domyślnej!)
            throw new BusinessException(
                    "Brak klucza szyfrującego security.credentials.keys.v" + keyVersion
                            + " (zmienna środowiskowa CREDENTIALS_AES_KEY_V" + keyVersion + ")",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
        byte[] keyBytes = Base64.getDecoder().decode(encoded.trim());
        if (keyBytes.length != KEY_BYTES) {
            throw new BusinessException(
                    "Klucz szyfrujący musi mieć 32 bajty (256 bitów) w Base64",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return new SecretKeySpec(keyBytes, "AES");
    }
}
