package pl.edu.pwr.io.config;

import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.servlet.server.ServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.LogoutConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * Konfiguracja bezpieczeństwa (Faza 2):
 *  - sesja w ciasteczkach HttpOnly (access 15 min + refresh z rotacją) – STATELESS
 *    bez HttpSession;
 *  - CSRF: CookieCsrfTokenRepository (Double Submit Cookie) + SpaCsrfTokenRequestHandler
 *    dla axios (nagłówek X-XSRF-TOKEN); wyłączenia: endpointy uwierzytelniane kluczem
 *    API (bez ciasteczek), webhooki, symulator (dev) i transporty SockJS /ws/**;
 *  - nagłówki bezpieczeństwa: HSTS, nosniff, X-Frame-Options DENY, Referrer-Policy,
 *    Permissions-Policy, CSP (API + Swagger);
 *  - CORS: jawne originy z konfiguracji + allowCredentials (ciasteczka sesyjne);
 *  - OIDC (opcjonalnie, security.oidc.enabled=true): oauth2Login z cookie-based
 *    AuthorizationRequestRepository i dopasowaniem zewnętrznego sub do users.
 */
@Configuration
public class SecurityConfig {

    /** Endpointy bez uwierzytelniania (strona publiczna, API publiczne, webhooki). */
    private static final String[] PUBLIC_ENDPOINTS = {
            "/",
            "/index.html",
            "/favicon.svg",
            "/icons.svg",
            "/assets/**",
            "/mapa",
            "/logowanie",
            "/zgloszenie",
            "/zgloszenie/**",
            "/rejestracja",
            "/weryfikacja",
            "/api/auth/**",
            "/api/complaints/**",
            // Publiczny, tylko-do-odczytu endpoint z ID zgłoszeń dla filtrów mapy (WF-72)
            "/api/community/map",
            // Symulator systemów zewnętrznych instytucji + webhooki (S7):
            // "zewnętrzny system urzędu" nie ma konta w portalu — uwierzytelnia się
            // kluczami API (X-Api-Key wychodzący) na poziomie kontrolera symulatora.
            "/external-simulator/**",
            "/inbound/**",
            // Otwarte statystyki, rankingi i katalog nagród (gamifikacja)
            "/api/stats/**",
            "/api/leaderboard/**",
            "/api/rewards",
            "/error",
            // WebSocket/SockJS: handshake z ciasteczkiem sesyjnym, autoryzacja
            // sesji STOMP w WebSocketConfig (CONNECT); transporty SockJS to POST bez CSRF
            "/ws/**",
            // Faza 6: Actuator działa na OSOBNYM porcie management (domyślnie 9090,
            // nieopublikowanym na zewnątrz) — główny serwer NIE serwuje /actuator.
            // Filtr bezpieczeństwa obowiązuje też na porcie management, więc
            // health/readiness/liveness/prometheus wymagają jawnego permitAll.
            "/actuator/health/**",
            "/actuator/info",
            "/actuator/prometheus",
            // Przepływ OIDC (redirect callback zewnętrznego IdP)
            "/login/**",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
    };

    /** Endpointy uwierzytelniane kluczem API / webhooki – bez ciasteczek, bez CSRF. */
    private static final String[] CSRF_EXCLUDED = {
            "/api/integration/**",
            // Faza 5: wersjonowany kontrakt integracji — klienci API (superaplikacje),
            // uwierzytelniani X-Api-Key bez ciasteczek
            "/api/v1/integration/**",
            "/inbound/**",
            "/external-simulator/**",
            "/ws/**"
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ApiKeyAuthFilter apiKeyAuthFilter;
    private final RateLimitFilter rateLimitFilter;
    private final int httpPort;
    private final int httpsPort;
    private final boolean oidcEnabled;
    private final String allowedOrigins;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            ApiKeyAuthFilter apiKeyAuthFilter,
            RateLimitFilter rateLimitFilter,
            @Value("${server.http.port:8080}") int httpPort,
            @Value("${server.port:8443}") int httpsPort,
            @Value("${security.oidc.enabled:false}") boolean oidcEnabled,
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.apiKeyAuthFilter = apiKeyAuthFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.httpPort = httpPort;
        this.httpsPort = httpsPort;
        this.oidcEnabled = oidcEnabled;
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    @org.springframework.context.annotation.Profile("!test")
    public ServletWebServerFactory servletContainer(){
        TomcatServletWebServerFactory tomcat = new TomcatServletWebServerFactory();
        tomcat.addAdditionalTomcatConnectors(createStandardConnection());
        return tomcat;
    }

    private Connector createStandardConnection(){
        Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
        connector.setScheme("http");
        connector.setPort(httpPort);
        connector.setSecure(false);
        return connector;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(
            UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthorizationRequestRepository<OAuth2AuthorizationRequest> authorizationRequestRepository() {
        return new HttpCookieOAuth2AuthorizationRequestRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            DaoAuthenticationProvider authenticationProvider,
            AuthorizationRequestRepository<OAuth2AuthorizationRequest> authorizationRequestRepository,
            OidcLoginSuccessHandler oidcLoginSuccessHandler
    ) throws Exception {
        http
                .cors(Customizer.withDefaults())
                // CSRF Double Submit Cookie: axios czyta XSRF-TOKEN i odsyła X-XSRF-TOKEN
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                        .ignoringRequestMatchers(CSRF_EXCLUDED))
                .headers(headers -> headers
                        // HSTS – aktywny dla żądań HTTPS (przez TLS/proxy z X-Forwarded-Proto)
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(Duration.ofDays(730).toSeconds())
                                .preload(true))
                        .frameOptions(frame -> frame.deny())
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                                        + "img-src 'self' data:; font-src 'self' data:; connect-src 'self' ws: wss:; "
                                        + "object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'"))
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicy(permissions -> permissions.policy(
                                "geolocation=(self), camera=(), microphone=(), payment=()")))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests((requests) -> requests
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/moderation/**").hasAnyRole("MODERATOR", "ADMIN")
                        .requestMatchers("/api/integration/**").hasRole("INTEGRATION")
                        // Faza 5: wersjonowany kontrakt integracji miejskiej (X-Api-Key)
                        .requestMatchers("/api/v1/integration/**").hasRole("INTEGRATION")
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .anyRequest().authenticated()
                )
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(LogoutConfigurer::permitAll);

        if (oidcEnabled) {
            // Gotowość na e-ID (Faza 2): Login.gov.pl / mObywatel / Nasz Wrocław –
            // rejestracja providera z konfiguracji (discovery issuer-uri, client-id/secret).
            http.oauth2Login(oauth -> oauth
                    .authorizationEndpoint(endpoint -> endpoint
                            .authorizationRequestRepository(authorizationRequestRepository))
                    .successHandler(oidcLoginSuccessHandler));
        }

        http.authenticationProvider(authenticationProvider);
        http.addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        // Jawne originy (Faza 2): ciasteczka sesyjne wymagają allowCredentials=true,
        // a przy wildcard "*" przeglądarka ich nie odsyła.
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank())
                .toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(
                HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE,
                "X-XSRF-TOKEN", "X-Requested-With"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
