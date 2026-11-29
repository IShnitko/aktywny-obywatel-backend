package pl.edu.pwr.io.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.config.JwtService;
import pl.edu.pwr.io.user.RefreshTokenService;
import pl.edu.pwr.io.user.TrustLevel;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * Powiązanie zewnętrznej tożsamości OIDC z kontem w users (Faza 2):
 *  - konto z tym samym oidc_subject → logowanie bez zmian;
 *  - konto lokalne z tym samym e-mailem → DOPIASZCZENIE tożsamości (podnosi
 *    trust_level do IDENTITY_VERIFIED);
 *  - brak konta → utworzenie konta z poziomem IDENTITY_VERIFIED.
 * Po sukcesie wystawiamy nasze ciasteczka sesji (access + refresh) i
 * przekierowujemy do aplikacji SPA – tokeny zewnętrznego IdP nie opuszczają
 * warstwy bezpieczeństwa.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OidcLoginSuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository users;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokens;
    private final AuthCookieService cookies;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Value("${app.oauth2.post-login-redirect:/}")
    private String postLoginRedirect;

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String corsOrigins;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
        String provider = token.getAuthorizedClientRegistrationId();
        Map<String, Object> claims = token.getPrincipal().getAttributes();
        String subject = token.getPrincipal().getName();
        String email = String.valueOf(claims.getOrDefault("email", "")).toLowerCase();

        User user = users.findByOidcSubject(subject).orElse(null);
        if (user == null && !email.isBlank()) {
            user = users.findByEmail(email).orElse(null);
        }

        if (user == null) {
            user = registerNewIdentity(provider, subject, email);
        } else if (user.getOidcSubject() == null) {
            // Dopiaszczenie tożsamości zewnętrznej do istniejącego konta (e-mail zgodny).
            user.setOidcProvider(provider);
            user.setOidcSubject(subject);
        }
        user.setTrustLevel(TrustLevel.IDENTITY_VERIFIED);
        user.setVerified(true);
        user = users.save(user);

        String accessToken = jwtService.generateToken(user.getEmail(), false);
        RefreshTokenService.IssuedToken issued =
                refreshTokens.issue(user.getId(), request.getHeader("User-Agent"), RefreshTokenService.hashIp(request.getRemoteAddr()));
        cookies.setSessionCookies(response, accessToken, issued.rawToken());

        log.info("Logowanie OIDC ({}): konto {} powiązane z sub={}", provider, user.getEmail(), subject);
        String target = corsOrigins.split(",")[0].trim() + postLoginRedirect;
        response.sendRedirect(target);
    }

    private User registerNewIdentity(String provider, String subject, String email) {
        User user = new User();
        user.setEmail(email.isBlank() ? provider + "-" + subject + "@oidc.invalid" : email);
        // Konto wyłącznie tożsamościowe: nie loguje się hasłem (losowy hash).
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setPhoneNumberHash("oidc-" + UUID.randomUUID());
        user.setVerified(true);
        user.setOidcProvider(provider);
        user.setOidcSubject(subject);
        user.setTrustLevel(TrustLevel.IDENTITY_VERIFIED);
        log.info("Utworzono konto z tożsamości zewnętrznej ({}): {}", provider, user.getEmail());
        return user;
    }
}
