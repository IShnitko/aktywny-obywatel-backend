package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import pl.edu.pwr.io.common.BusinessException;

import static org.junit.jupiter.api.Assertions.*;

class PhoneHasherTest {
    private static final String KEY = "test-phone-hash-key-0123456789abcdef";

    @Test
    void hashIsDeterministicKeyedHmacSha256() {
        PhoneHasher hasher = new PhoneHasher(KEY);
        String hash = hasher.hash("+48123456789");
        assertEquals(hash, hasher.hash("+48123456789"));
        assertEquals(64, hash.length());
        assertNotEquals(hash, new PhoneHasher(KEY.replace('t', 'x')).hash("+48123456789"));
    }

    @Test
    void rejectsMissingOrShortKey() {
        assertThrows(IllegalStateException.class, () -> new PhoneHasher(""));
        assertThrows(IllegalStateException.class, () -> new PhoneHasher("short"));
    }

    @Test
    void phoneValidationNormalizesSeparatorsAndEnforcesLength() {
        assertEquals("+48123456789", AuthService.validatePhoneNumber("+48 123-456-789"));
        assertThrows(BusinessException.class, () -> AuthService.validatePhoneNumber("+4812345"));
    }
}
