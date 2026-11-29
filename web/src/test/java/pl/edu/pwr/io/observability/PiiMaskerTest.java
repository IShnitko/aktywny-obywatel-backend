package pl.edu.pwr.io.observability;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Faza 6: testy maskowania PII/sekretów w logach (invariant „żadnych sekretów w logach").
 */
class PiiMaskerTest {

    @Test
    void masksEmail() {
        String out = PiiMasker.mask("Login mieszkaniec@przyklad.pl nieudany");
        assertFalse(out.contains("mieszkaniec@przyklad.pl"));
        assertTrue(out.contains("[MASKED_EMAIL]"));
    }

    @Test
    void masksJwt() {
        String jwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c";
        String out = PiiMasker.mask("Auth: " + jwt);
        assertFalse(out.contains(jwt));
        assertTrue(out.contains("[MASKED_JWT]"));
    }

    @Test
    void masksBearerToken() {
        String out = PiiMasker.mask("Authorization: Bearer abc123def456ghi789");
        assertFalse(out.contains("abc123def456ghi789"));
        assertTrue(out.contains("[MASKED_TOKEN]"));
        // słowo „Bearer" zostaje dla czytelności logu
        assertTrue(out.contains("Bearer"));
    }

    @Test
    void masksApiKeyValue() {
        String out = PiiMasker.mask("apiKey=dev-outbound-key-456 odrzucony");
        assertFalse(out.contains("dev-outbound-key-456"));
        assertTrue(out.contains("apiKey=[MASKED]"));
    }

    @Test
    void masksJsonQuotedKeyValue() {
        String out = PiiMasker.mask("{\"apiKey\": \"super-sekret-123\", \"user\": \"jan\"}");
        assertFalse(out.contains("super-sekret-123"));
        assertTrue(out.contains("\"apiKey\": \"[MASKED]\""));
        // pole bez znaczenia sekretowego zostaje nietknięte
        assertTrue(out.contains("\"user\": \"jan\""));
    }

    @Test
    void masksNestedPasswordBehindGenericKeyword() {
        // regresja: słowo "Secret:" nie może "zdetonować" maskowania tak, by
        // pozostała wartość wewnętrznego klucza "password"
        String out = PiiMasker.mask("Secret: \"password\":\"b3stp0ss\"");
        assertFalse(out.contains("b3stp0ss"));
    }

    @Test
    void masksPasswordColonValue() {
        String out = PiiMasker.mask("Błąd konfiguracji password: h4sl0-deweloperski");
        assertFalse(out.contains("h4sl0-deweloperski"));
    }

    @Test
    void masksSessionCookies() {
        String out = PiiMasker.mask("ao_refresh=tok123456; ao_access=jwt098765; XSRF-TOKEN=csrf12345");
        assertFalse(out.contains("tok123456"));
        assertFalse(out.contains("jwt098765"));
        assertFalse(out.contains("csrf12345"));
    }

    @Test
    void masksDemoInstitutionKeys() {
        String out = PiiMasker.mask("Instytucja ZDIUM klucz zdium-int-key-2026 zapisany");
        assertFalse(out.contains("zdium-int-key-2026"));
        assertTrue(out.contains("[MASKED_KEY]"));
    }

    @Test
    void masksEmailInsideStackTraceLikeString() {
        String out = PiiMasker.mask("RuntimeException boom jan@kowalski.pl at line 3");
        assertFalse(out.contains("jan@kowalski.pl"));
    }

    @Test
    void keepsNonSensitiveText() {
        String message = "Dostarczono zgłoszenie #42 do ZZM kanałem REST_PUSH";
        assertEquals(message, PiiMasker.mask(message));
    }

    @Test
    void handlesNullAndEmpty() {
        assertNull(PiiMasker.mask(null));
        assertEquals("", PiiMasker.mask(""));
    }

    @ParameterizedTest
    @CsvSource({
            "mieszkaniec@example.com",
            "JAN.KOWALSKI+TAG@sub.serwer-wroclaw.pl",
            "x_api-key=abcdef123456"
    })
    void masksParametrized(String input) {
        String out = PiiMasker.mask("kontekst " + input);
        assertFalse(out.contains(input));
    }
}
