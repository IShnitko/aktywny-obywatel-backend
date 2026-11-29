package pl.edu.pwr.io.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Zarządzanie ciasteczkami sesji (Faza 2): access token (JWT, 15 min) oraz
 * refresh token przechowywane są w ciasteczkach HttpOnly + SameSite=Strict,
 * niedostępnych dla JavaScriptu (ochrona przed XSS). Flagę Secure włącza się
 * właściwością app.cookie.secure (wymagana w profilu prod – sprawdza ją
 * ProductionPropertiesGuard).
 *
 * Refresh cookie jest ograniczony do ścieżki /api/auth (rotacja + logout) –
 * nie opuszcza przeglądarki przy zwykłych żądaniach.
 */
@Service
public class AuthCookieService {

    public static final String ACCESS_COOKIE = "ao_access";
    public static final String REFRESH_COOKIE = "ao_refresh";
    public static final String REFRESH_PATH = "/api/auth";

    private final boolean secure;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;

    public AuthCookieService(
            @Value("${app.cookie.secure:true}") boolean secure,
            @Value("${jwt.default-ttl-seconds:900}") long accessTtlSeconds,
            @Value("${security.refresh-ttl-seconds:1209600}") long refreshTtlSeconds) {
        this.secure = secure;
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    /** Ustawia parę ciasteczek sesji (access + refresh) po loginie/rotacji. */
    public void setSessionCookies(HttpServletResponse response, String accessToken, String refreshToken) {
        addCookie(response, ACCESS_COOKIE, accessToken, "/", accessTtlSeconds);
        addCookie(response, REFRESH_COOKIE, refreshToken, REFRESH_PATH, refreshTtlSeconds);
    }

    /** Usuwa oba ciasteczka (logout / unieważnienie sesji). */
    public void clearSessionCookies(HttpServletResponse response) {
        addCookie(response, ACCESS_COOKIE, null, "/", 0);
        addCookie(response, REFRESH_COOKIE, null, REFRESH_PATH, 0);
    }

    /** Odczyt ciasteczka po nazwie (używane też przez filtry i WebSocket). */
    public static String cookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    /**
     * Ciasteczko z atrybutem SameSite wymaga nagłówka Set-Cookie – standardowe
     * API Cookie (jakarta.servlet.http.Cookie) nie udostępnia SameSite.
     * Wartość tokena jest Base64URL / JWT (znak „;”, „,” niedozwolone w RFC 6265).
     */
    private void addCookie(HttpServletResponse response, String name, String value, String path, long maxAgeSeconds) {
        StringBuilder header = new StringBuilder();
        header.append(name).append('=');
        if (value == null || value.isBlank()) {
            header.append("\"\""); // usunięcie: Max-Age=0
        } else {
            header.append(value);
        }
        header.append("; Max-Age=").append(maxAgeSeconds);
        header.append("; Path=").append(path);
        header.append("; HttpOnly");
        header.append("; SameSite=Strict");
        if (secure) {
            header.append("; Secure");
        }
        response.addHeader(HttpHeaders.SET_COOKIE, header.toString());
    }
}
