package pl.edu.pwr.io;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/**
 * Keyed hash (HMAC-SHA256) of phone numbers. Unlike a plain digest, it cannot be
 * brute-forced offline without the server-side key.
 */
@Component
public class PhoneHasher {
    private static final int MIN_KEY_BYTES = 32;
    private final byte[] key;

    public PhoneHasher(@Value("${app.phone-hash-key:}") String key) {
        if (key == null || key.getBytes(StandardCharsets.UTF_8).length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "app.phone-hash-key (env PHONE_HASH_KEY) must be set to at least " + MIN_KEY_BYTES + " characters");
        }
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    public String hash(String phoneNumber) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(phoneNumber.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error hashing phone number", e);
        }
    }
}
