package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;

import java.util.List;
import java.util.UUID;

/**
 * Zarządzanie wydziałami i regułami routingu (panel admina).
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class RoutingAdminService {

    private final DepartmentRepository departmentRepository;
    private final RoutingRuleRepository ruleRepository;
    private final BCryptPasswordEncoder keyEncoder = new BCryptPasswordEncoder(10);

    /* ===================== WYDZIAŁY ===================== */

    @Transactional(readOnly = true)
    public List<DepartmentDto> getDepartments() {
        return departmentRepository.findAll().stream().map(DepartmentDto::from).toList();
    }

    public DepartmentDto createDepartment(DepartmentDto dto) {
        if (dto.name() == null || dto.name().isBlank()) {
            throw new BusinessException("Nazwa wydziału jest wymagana", HttpStatus.BAD_REQUEST);
        }
        if (departmentRepository.existsByName(dto.name())) {
            throw new BusinessException("Wydział o tej nazwie już istnieje", HttpStatus.CONFLICT);
        }
        Department d = new Department();
        d.setName(dto.name());
        d.setEmail(dto.email());
        d.setApiUrl(dto.apiUrl());
        applyIntegrationSettings(d, dto);
        return DepartmentDto.from(departmentRepository.save(d));
    }

    public DepartmentDto updateDepartment(Long id, DepartmentDto dto) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Wydział nie istnieje", HttpStatus.NOT_FOUND));
        if (dto.name() != null && !dto.name().isBlank()) d.setName(dto.name());
        if (dto.email() != null) d.setEmail(dto.email());
        if (dto.apiUrl() != null) d.setApiUrl(dto.apiUrl());
        applyIntegrationSettings(d, dto);
        return DepartmentDto.from(departmentRepository.save(d));
    }

    private void applyIntegrationSettings(Department department, DepartmentDto dto) {
        if (dto.integrationType() != null) department.setIntegrationType(dto.integrationType());
        if (dto.oauthTokenUrl() != null) department.setOauthTokenUrl(dto.oauthTokenUrl());
        if (dto.oauthClientId() != null) department.setOauthClientId(dto.oauthClientId());
        if (dto.oauthSecretReference() != null) department.setOauthSecretReference(dto.oauthSecretReference());
        if (dto.oauthScope() != null) department.setOauthScope(dto.oauthScope());
        if (dto.open311ServiceCode() != null) department.setOpen311ServiceCode(dto.open311ServiceCode());
    }

    public void deleteDepartment(Long id) {
        if (!departmentRepository.existsById(id)) {
            throw new BusinessException("Wydział nie istnieje", HttpStatus.NOT_FOUND);
        }
        departmentRepository.deleteById(id);
    }

    /* ===================== KLUCZ API URZĘDU ===================== */

    /**
     * Generuje nowy klucz API dla wydziału (rotacja - stary natychmiast traci ważność).
     * Zwraca surowy klucz TYLKO raz; w bazie zapisywany jest jego hash.
     */
    public String generateApiKey(Long departmentId) {
        Department d = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new BusinessException("Wydział nie istnieje", HttpStatus.NOT_FOUND));
        String rawKey = "dep_" + departmentId + "_" + UUID.randomUUID().toString().replace("-", "");
        d.setApiKeyHash(keyEncoder.encode(rawKey));
        departmentRepository.save(d);
        log.info("Wygenerowano nowy klucz API dla wydziału #{} ({})", departmentId, d.getName());
        return rawKey;
    }

    /**
     * Znajduje wydział pasujący do podanego surowego klucza (porównanie hashy).
     * Zwraca null, jeśli żaden nie pasuje.
     */
    @Transactional(readOnly = true)
    public Department findByApiKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) return null;
        for (Department d : departmentRepository.findAll()) {
            if (d.getApiKeyHash() != null && keyEncoder.matches(rawKey, d.getApiKeyHash())) {
                return d;
            }
        }
        return null;
    }

    /* ===================== REGUŁY ROUTINGU ===================== */

    @Transactional(readOnly = true)
    public List<RoutingRuleDto> getRules() {
        return ruleRepository.findAll().stream().map(RoutingRuleDto::from).toList();
    }

    /**
     * Zapisuje (upsert) listę reguł przesłaną z panelu.
     * Reguła jest identyfikowana po kategorii.
     */
    public List<RoutingRuleDto> saveRules(List<RoutingRuleDto> rules) {
        if (rules == null) {
            throw new BusinessException("Brak reguł do zapisania", HttpStatus.BAD_REQUEST);
        }
        for (RoutingRuleDto dto : rules) {
            if (dto.category() == null || dto.category().isBlank()) continue;
            RoutingRule rule = ruleRepository.findByCategory(dto.category())
                    .orElseGet(RoutingRule::new);
            rule.setCategory(dto.category());
            rule.setDepartmentName(dto.department());
            rule.setChannel(dto.channel() != null ? dto.channel() : "email");
            ruleRepository.save(rule);
        }
        log.info("Zapisano {} reguł routingu", rules.size());
        return getRules();
    }
}
