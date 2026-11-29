package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * Zarządzanie konfiguracją adapterów integracyjnych instytucji (Faza 5):
 * typ adaptera (REST_PUSH / OPEN311 / TEMPLATE / EMAIL), autoryzacja
 * (NONE / API_KEY / OAUTH_CC), format ładunku (JSON/XML), szablon mapowania
 * pól i szyfrowane sekrety (AES-256-GCM przez InstitutionCredentialsCipher).
 * Sekrety nigdy nie wracają w DTO — tylko flaga hasCredentials.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class InstitutionIntegrationService {

    private static final Set<String> ADAPTERS = Set.of("REST_PUSH", "OPEN311", "TEMPLATE", "EMAIL");
    private static final Set<String> AUTH_TYPES = Set.of("NONE", "API_KEY", "OAUTH_CC");
    private static final Set<String> FORMATS = Set.of("JSON", "XML");

    private final InstitutionIntegrationRepository repository;
    private final DepartmentRepository departmentRepository;
    private final InstitutionCredentialsCipher credentialsCipher;

    /* ===================== DTO ===================== */

    /**
     * @param secret opcjonalny NOWY sekret (klucz API / client_secret) — przyjmowany,
     *               szyfrowany i NIGDY nie zwracany; null = zachowaj istniejący.
     */
    public record IntegrationConfig(
            String adapterType,
            String authType,
            String tokenUrl,
            String clientId,
            String scope,
            String payloadFormat,
            String mappingTemplate,
            String secret,
            boolean pollEnabled,
            int pollIntervalMinutes,
            boolean hasCredentials,
            LocalDateTime updatedAt) {}

    /* ===================== Odczyt ===================== */

    @Transactional(readOnly = true)
    public IntegrationConfig getView(Long departmentId) {
        InstitutionIntegration cfg = repository.findByDepartmentId(departmentId).orElse(null);
        if (cfg == null) {
            return new IntegrationConfig("REST_PUSH", "API_KEY", null, null, null,
                    "JSON", null, null, false, 60, false, null);
        }
        return new IntegrationConfig(cfg.getAdapterType(), cfg.getAuthType(), cfg.getTokenUrl(),
                cfg.getClientId(), cfg.getScope(), cfg.getPayloadFormat(), cfg.getMappingTemplate(),
                null, cfg.isPollEnabled(), cfg.getPollIntervalMinutes(),
                cfg.getCredentialsEnc() != null && !cfg.getCredentialsEnc().isBlank(), cfg.getUpdatedAt());
    }

    /* ===================== Zapis ===================== */

    public IntegrationConfig save(Long departmentId, IntegrationConfig dto) {
        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> BusinessException.notFound("Wydział nie istnieje"));

        String adapterType = normalize(dto.adapterType(), "REST_PUSH", ADAPTERS, "adapterType");
        String authType = normalize(dto.authType(), "API_KEY", AUTH_TYPES, "authType");
        String format = normalize(dto.payloadFormat(), "JSON", FORMATS, "payloadFormat");

        if ("OAUTH_CC".equals(authType) && (dto.tokenUrl() == null || dto.tokenUrl().isBlank())) {
            throw new BusinessException("Autoryzacja OAUTH_CC wymaga tokenUrl (endpoint tokena)",
                    HttpStatus.BAD_REQUEST);
        }

        InstitutionIntegration cfg = repository.findByDepartmentId(departmentId)
                .orElseGet(InstitutionIntegration::new);
        cfg.setDepartmentId(departmentId);
        cfg.setAdapterType(adapterType);
        cfg.setAuthType(authType);
        cfg.setTokenUrl(blankToNull(dto.tokenUrl()));
        cfg.setClientId(blankToNull(dto.clientId()));
        cfg.setScope(blankToNull(dto.scope()));
        cfg.setPayloadFormat(format);
        cfg.setMappingTemplate(blankToNull(dto.mappingTemplate()));
        cfg.setPollEnabled(dto.pollEnabled());
        cfg.setPollIntervalMinutes(Math.max(1, dto.pollIntervalMinutes()));
        if (dto.secret() != null && !dto.secret().isBlank()) {
            cfg.setCredentialsEnc(credentialsCipher.encrypt(dto.secret()));
        }
        cfg.setUpdatedAt(LocalDateTime.now());
        repository.save(cfg);
        log.info("Zapisano konfigurację integracji wydziału #{} '{}' (adapter={}, auth={}, format={})",
                departmentId, department.getName(), adapterType, authType, format);
        return getView(departmentId);
    }

    /** Usunięcie konfiguracji adaptera (powrót na zachowanie domyślne). */
    public void delete(Long departmentId) {
        repository.findByDepartmentId(departmentId)
                .ifPresentOrElse(repository::delete, () -> {
                    throw BusinessException.notFound("Brak konfiguracji integracji dla wydziału");
                });
    }

    private static String normalize(String value, String fallback, Set<String> allowed, String field) {
        if (value == null || value.isBlank()) return fallback;
        String normalized = value.trim().toUpperCase();
        if (!allowed.contains(normalized)) {
            throw new BusinessException("Niedozwolona wartość " + field + ": " + value
                    + " (dozwolone: " + allowed + ")", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
