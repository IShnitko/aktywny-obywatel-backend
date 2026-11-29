package pl.edu.pwr.io.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * Obsługa CSRF dla aplikacji SPA (Faza 2, wg dokumentacji Spring Security):
 * - żądania z nagłówkiem X-XSRF-TOKEN (axios odczytuje ciasteczko XSRF-TOKEN)
 *   walidowane są jako wartość surowa (CsrfTokenRequestAttributeHandler);
 * - żądania z parametrem _csrf (formularze) obsługiwane przez XorCsrfTokenRequestAttributeHandler.
 * Wyłączenie deferred loading (setCsrfRequestAttributeName(null)) gwarantuje,
 * że ciasteczko XSRF-TOKEN zostanie zapisane już przy pierwszym żądaniu GET.
 */
public class SpaCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {

    private final XorCsrfTokenRequestAttributeHandler delegate = new XorCsrfTokenRequestAttributeHandler();

    public SpaCsrfTokenRequestHandler() {
        delegate.setCsrfRequestAttributeName(null);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        this.delegate.handle(request, response, csrfToken);
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        if (StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()))) {
            return super.resolveCsrfTokenValue(request, csrfToken);
        }
        return this.delegate.resolveCsrfTokenValue(request, csrfToken);
    }
}
