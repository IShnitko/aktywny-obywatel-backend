package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Konfiguracja adaptera wychodzącego instytucji (Faza 5). Jedna pozycja na
 * wydział (departments). Określa sposób doręczenia zgłoszenia do systemu
 * zewnętrznego oraz autoryzację:
 *
 *  adapterType: REST_PUSH (kanoniczny JSON), OPEN311 (GeoReport v2),
 *               TEMPLATE (szablon pól JSON/XML), EMAIL (kanał awaryjny/podstawowy)
 *  authType:    NONE | API_KEY (X-Api-Key) | OAUTH_CC (OAuth 2.0 client_credentials,
 *               token cache'owany do expires_in)
 *
 * Sekrety (klucz API / client_secret) NIGDY nie są trzymane w postaci jawnej —
 * credentials_enc to AES-256-GCM (jak outbound_credentials_enc z Fazy 2).
 */
@Entity
@Table(name = "institution_integrations")
@Data
@NoArgsConstructor
public class InstitutionIntegration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "department_id", nullable = false, unique = true)
    private Long departmentId;

    /** REST_PUSH | OPEN311 | TEMPLATE | EMAIL */
    @Column(name = "adapter_type", nullable = false, length = 30)
    private String adapterType = "REST_PUSH";

    /** NONE | API_KEY | OAUTH_CC */
    @Column(name = "auth_type", nullable = false, length = 30)
    private String authType = "API_KEY";

    /** Endpoint tokena OAuth 2.0 (wymagany dla OAUTH_CC). */
    @Column(name = "token_url", length = 500)
    private String tokenUrl;

    @Column(name = "client_id", length = 255)
    private String clientId;

    @Column(name = "scope", length = 255)
    private String scope;

    /** JSON | XML */
    @Column(name = "payload_format", nullable = false, length = 10)
    private String payloadFormat = "JSON";

    /** Szablon mapowania pól z placeholderami ${pole} (CanonicalComplaintPayload). */
    @Column(name = "mapping_template", columnDefinition = "TEXT")
    private String mappingTemplate;

    /** AES-256-GCM: {"apiKey":"..."} lub {"clientSecret":"..."}. */
    @Column(name = "credentials_enc", columnDefinition = "TEXT")
    private String credentialsEnc;

    /** Okresowy polling statusu zewnętrznego (Open311 GeoReport v2). */
    @Column(name = "poll_enabled", nullable = false)
    private boolean pollEnabled = false;

    @Column(name = "poll_interval_minutes", nullable = false)
    private int pollIntervalMinutes = 60;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
