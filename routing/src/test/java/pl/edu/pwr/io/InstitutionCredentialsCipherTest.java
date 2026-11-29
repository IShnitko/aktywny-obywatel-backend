package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import pl.edu.pwr.io.common.BusinessException;

import org.springframework.core.env.Environment;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@DisplayName("InstitutionCredentialsCipher – AES-256-GCM z wersjonowaniem klucza (rotacja)")
class InstitutionCredentialsCipherTest {

    private static final byte[] KEY_V1 = new byte[32];
    private static final byte[] KEY_V2 = new byte[32];

    static {
        new java.security.SecureRandom().nextBytes(KEY_V1);
        new java.security.SecureRandom().nextBytes(KEY_V2);
    }

    private InstitutionCredentialsCipher cipherWith(String... entries) {
        Environment env = Mockito.mock(Environment.class);
        Map<String, String> props = new HashMap<>();
        for (int i = 0; i + 1 < entries.length; i += 2) {
            props.put(entries[i], entries[i + 1]);
        }
        when(env.getProperty(Mockito.anyString())).thenAnswer(
                inv -> props.get(inv.getArgument(0, String.class)));
        return new InstitutionCredentialsCipher(env, 1);
    }

    @Test
    @DisplayName("Szyfrowanie i odszyfrowanie pełne: sekret wraca identyczny")
    void encryptDecryptRoundtrip() {
        InstitutionCredentialsCipher cipher = cipherWith(
                "security.credentials.keys.v1", Base64.getEncoder().encodeToString(KEY_V1));
        String stored = cipher.encrypt("zdium-secret-api-key-2026");

        assertTrue(stored.startsWith("v1:"));
        assertFalse(stored.contains("zdium-secret"),
                "sekret nie może występować w kryptogramie jawnym");
        assertEquals("zdium-secret-api-key-2026", cipher.decrypt(stored));
    }

    @Test
    @DisplayName("Ta sama treść → różne kryptogramy (losowy IV)")
    void randomIvProducesDifferentCiphertext() {
        InstitutionCredentialsCipher cipher = cipherWith(
                "security.credentials.keys.v1", Base64.getEncoder().encodeToString(KEY_V1));
        assertNotEquals(cipher.encrypt("ten-sam-sekret"), cipher.encrypt("ten-sam-sekret"));
    }

    @Test
    @DisplayName("Rotacja: rekord zaszyfrowany v1 odszyfrowuje się po dodaniu starego klucza")
    void keyRotationSupport() {
        InstitutionCredentialsCipher cipher = cipherWith(
                "security.credentials.keys.v1", Base64.getEncoder().encodeToString(KEY_V1));
        String storedV1 = cipher.encrypt("stary-sekret-instytucji");

        InstitutionCredentialsCipher rotated = new InstitutionCredentialsCipher(envWithKeys(), 2);
        String storedV2 = rotated.encrypt("nowy-sekret-instytucji");
        assertTrue(storedV2.startsWith("v2:"));

        assertEquals("stary-sekret-instytucji", rotated.decrypt(storedV1));
        assertEquals("nowy-sekret-instytucji", rotated.decrypt(storedV2));
    }

    private Environment envWithKeys() {
        Environment env = Mockito.mock(Environment.class);
        Map<String, String> props = new HashMap<>();
        props.put("security.credentials.keys.v1", Base64.getEncoder().encodeToString(KEY_V1));
        props.put("security.credentials.keys.v2", Base64.getEncoder().encodeToString(KEY_V2));
        when(env.getProperty(Mockito.anyString())).thenAnswer(
                inv -> props.get(inv.getArgument(0, String.class)));
        return env;
    }

    @Test
    @DisplayName("Fail-fast: brak klucza dla wersji → BusinessException (sekret nie zapisany nieszyfrowany)")
    void missingKeyFailsFast() {
        InstitutionCredentialsCipher cipher = cipherWith(); // brak jakichkolwiek kluczy
        assertThrows(BusinessException.class, () -> cipher.encrypt("sekretna-instytucja"));
    }

    @Test
    @DisplayName("Klucz o złej długości odrzucony (musi być 32 bajty)")
    void wrongKeyLengthRejected() {
        InstitutionCredentialsCipher cipher = cipherWith(
                "security.credentials.keys.v1", Base64.getEncoder().encodeToString(new byte[16]));
        assertThrows(BusinessException.class, () -> cipher.encrypt("sekret"));
    }

    @Test
    @DisplayName("Uszkodzony/zmodyfikowany kryptogram nie odszyfrowuje się (tag GCM)")
    void tamperedCiphertextRejected() {
        InstitutionCredentialsCipher cipher = cipherWith(
                "security.credentials.keys.v1", Base64.getEncoder().encodeToString(KEY_V1));
        String stored = cipher.encrypt("sekret-instytucji");
        char[] chars = stored.toCharArray();
        chars[chars.length - 3] ^= 1; // zaburzenie ostatniego bajtu
        assertThrows(BusinessException.class, () -> cipher.decrypt(new String(chars)));
    }
}
