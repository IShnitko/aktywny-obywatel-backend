package pl.edu.pwr.io.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.RoutingAdminService;

import java.io.IOException;
import java.util.List;

/**
 * Filtr autoryzacji po kluczu API dla endpointów integracyjnych (/api/integration/**).
 * Każdy urząd ma WŁASNY klucz (X-Api-Key). Filtr znajduje wydział pasujący do klucza
 * i zapisuje jego nazwę w atrybucie żądania - dzięki temu urząd może operować
 * tylko na zgłoszeniach swojego wydziału.
 */
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final String HEADER = "X-Api-Key";
    /** Prefiksy ścieżek integracyjnych (klucz API): /api/integration + /api/v1/integration (Faza 5). */
    private static final String[] PATH_PREFIXES = {"/api/integration", "/api/v1/integration"};
    /** Nazwa wydziału ustalona na podstawie klucza - odczytywana w kontrolerze. */
    public static final String ATTR_DEPARTMENT = "integration.department";

    private final RoutingAdminService routingAdminService;

    public ApiKeyAuthFilter(RoutingAdminService routingAdminService) {
        this.routingAdminService = routingAdminService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path != null && startsWithAny(path, PATH_PREFIXES)) {
            String provided = request.getHeader(HEADER);
            Department dept = routingAdminService.findByApiKey(provided);
            if (dept == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"Invalid or missing API key\"}");
                return;
            }
            // Klucz poprawny - zapamiętujemy, do którego wydziału należy
            request.setAttribute(ATTR_DEPARTMENT, dept.getName());
            var auth = new UsernamePasswordAuthenticationToken(
                    "integration:" + dept.getName(), null,
                    List.of(new SimpleGrantedAuthority("ROLE_INTEGRATION")));
            SecurityContextHolder.getContext().setAuthentication(auth);
        }
        chain.doFilter(request, response);
    }

    private static boolean startsWithAny(String path, String... prefixes) {
        for (String prefix : prefixes) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
