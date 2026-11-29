package pl.edu.pwr.io.observability;

import java.util.regex.Pattern;

/**
 * Maskowanie danych osobowych i sekretów w komunikatach logów (Faza 6, RODO /
 * invariant „żadnych sekretów w logach"): e-maile, tokeny JWT (Bearer), klucze
 * API, hasła i ciasteczka sesyjne nie mogą trafić do logów aplikacji.
 *
 * Używane przez {@link PiiMaskingMessageConverter} (wzorzec dev) oraz przez
 * layout JSON profilu prod (logback-spring.xml, reguła {@code %maskedMsg}).
 *
 * Zamiana następuje w ustalonej kolejności: najpierw konkretne formaty
 * (JWT, Bearer, klucz=wartość, ciasteczko), na końcu generyczny e-mail.
 * Konserwatywne podejście: false-positive (przemaskowany fragment zwykłego
 * tekstu przypominający sekret) jest bezpieczniejszy niż wyciek.
 */
public final class PiiMasker {

    public static final String MASK_EMAIL = "[MASKED_EMAIL]";
    public static final String MASK_JWT = "[MASKED_JWT]";
    public static final String MASK_TOKEN = "[MASKED_TOKEN]";
    public static final String MASK_SECRET = "[MASKED]";
    public static final String MASK_KEY = "[MASKED_KEY]";

    /** Zwykły e-mail (np. mieszkaniec@przyklad.pl). */
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9._%+'\\-]+@[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)+");

    /** Token JWT: trzy segmenty Base64url zaczynające się od „eyJ". */
    private static final Pattern JWT = Pattern.compile(
            "eyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}");

    /** Nagłówek Authorization: Bearer <token>. */
    private static final Pattern BEARER = Pattern.compile(
            "(?i)(bearer\\s+)[A-Za-z0-9._~+/=\\-]{8,}");

    /** Klucz/wartość w formacie JSON (klucz i wartość w cudzysłowach): "apiKey": "...".
     *  Uruchamiany PIERWSZY — inaczej słowo „Secret:" w tekście mogłoby zatłumić
     *  kolejny klucz i pozostawić wartość w logu (wykryte w testach maskowania). */
    private static final Pattern KEY_VALUE_JSON = Pattern.compile(
            "(?i)(\"(?:x[_-]?api[_-]?key|api[_-]?key|access[_-]?key|secret[_-]?key|outbound[_-]?key"
                    + "|int[_-]?key|client[_-]?secret|password|passwd|pwd|passphrase"
                    + "|authorization|credentials|secret)\"\\s*[:=]\\s*\")([^\"]*)\"");

    /** Klucz/wartość w zwykłym tekście: apiKey=..., password: ... (wartość bez cudzysłowów). */
    private static final Pattern KEY_VALUE_PLAIN = Pattern.compile(
            "(?i)(\\b(?:x[_-]?api[_-]?key|api[_-]?key|access[_-]?key|secret[_-]?key|outbound[_-]?key"
                    + "|int[_-]?key|client[_-]?secret|password|passwd|pwd|passphrase"
                    + "|credentials|secret)\\b\\s*[:=]\\s*\"?)[A-Za-z0-9._~+/=\\-]{6,}");

    /** Ciasteczka sesyjne: ao_access, ao_refresh, JSESSIONID, XSRF-TOKEN. */
    private static final Pattern COOKIE = Pattern.compile(
            "(?i)((?:ao_access|ao_refresh|jsessionid|xsrf-token)\\s*=\\s*)[^;\\s\"']+");

    /** Demo-klucze instytucji w formacie *-int-key-<rocznik> / *-outbound-key-*. */
    private static final Pattern DEMO_KEY = Pattern.compile(
            "(?i)\\b[a-z0-9]+[-_](?:int|outbound|api)[-_]key[-_][a-z0-9]{2,}");

    private PiiMasker() {
        // utility class
    }

    /**
     * Maskuje PII/sekrety w komunikacie logu. Null/empty przekazywane dalej.
     */
    public static String mask(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String out = JWT.matcher(message).replaceAll(java.util.regex.Matcher.quoteReplacement(MASK_JWT));
        out = BEARER.matcher(out).replaceAll("$1" + MASK_TOKEN);
        // JSON "klucz": "wartość" — przed plain (patrz komentarz KEY_VALUE_JSON)
        out = KEY_VALUE_JSON.matcher(out).replaceAll("$1" + MASK_SECRET + "\"");
        out = KEY_VALUE_PLAIN.matcher(out).replaceAll("$1" + MASK_SECRET);
        out = COOKIE.matcher(out).replaceAll("$1" + MASK_SECRET);
        out = DEMO_KEY.matcher(out).replaceAll(MASK_KEY);
        out = EMAIL.matcher(out).replaceAll(MASK_EMAIL);
        return out;
    }
}
