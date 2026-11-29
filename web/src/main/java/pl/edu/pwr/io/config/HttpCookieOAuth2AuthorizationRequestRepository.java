package pl.edu.pwr.io.config;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Base64;
import java.util.Optional;

/**
 * Przechowuje OAuth2AuthorizationRequest w krótkotrwałym ciasteczku zamiast
 * HttpSession (Faza 2): aplikacja pozostaje stateless, a przepływ OIDC działa
 * przy przekierowaniu z powrotem z zewnętrznego IdP. Ciasteczko ma SameSite=Lax
 * (wymagane: przeglądarka musi odesłać je przy powrocie z przekierowania GET
 * spoza serwisu) i wygasa po 10 minutach.
 */
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String OAUTH2_AUTH_REQUEST_COOKIE = "ao_oidc_auth_req";
    private static final int COOKIE_EXPIRE_SECONDS = 600;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return Optional.ofNullable(cookieValue(request))
                .flatMap(this::deserialize)
                .orElse(null);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            deleteCookie(response);
            return;
        }
        String serialized = serialize(authorizationRequest);
        addCookie(response, serialized);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                 HttpServletResponse response) {
        OAuth2AuthorizationRequest loaded = loadAuthorizationRequest(request);
        deleteCookie(response);
        return loaded;
    }

    private String cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (OAUTH2_AUTH_REQUEST_COOKIE.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String serialize(OAuth2AuthorizationRequest authorizationRequest) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(authorizationRequest);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (Exception e) {
            throw new IllegalStateException("Nie udało się zapisać żądania autoryzacji OIDC", e);
        }
    }

    private Optional<OAuth2AuthorizationRequest> deserialize(String value) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(value);
            return Optional.of(objectMapper.readValue(bytes, OAuth2AuthorizationRequest.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private void addCookie(HttpServletResponse response, String value) {
        String header = OAUTH2_AUTH_REQUEST_COOKIE + "=" + value
                + "; Max-Age=" + COOKIE_EXPIRE_SECONDS
                + "; Path=/login/oauth2"
                + "; HttpOnly; SameSite=Lax";
        response.addHeader(HttpHeaders.SET_COOKIE, header);
    }

    private void deleteCookie(HttpServletResponse response) {
        String header = OAUTH2_AUTH_REQUEST_COOKIE + "=\"\""
                + "; Max-Age=0; Path=/login/oauth2"
                + "; HttpOnly; SameSite=Lax";
        response.addHeader(HttpHeaders.SET_COOKIE, header);
    }
}
