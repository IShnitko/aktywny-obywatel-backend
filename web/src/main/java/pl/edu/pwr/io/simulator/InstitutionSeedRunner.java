package pl.edu.pwr.io.simulator;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.Department;
import pl.edu.pwr.io.DepartmentRepository;
import pl.edu.pwr.io.InstitutionChannels;
import pl.edu.pwr.io.InstitutionCredentialsCipher;
import pl.edu.pwr.io.InstitutionIntegration;
import pl.edu.pwr.io.InstitutionIntegrationRepository;
import pl.edu.pwr.io.RoutingRule;
import pl.edu.pwr.io.RoutingRuleRepository;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Inicjalizacja środowiska demo integracji (scenariusz S7 + Faza 5):
 *  - rejestruje klucze API instytucji (X-Api-Key → skrót BCrypt w departments.api_key_hash),
 *  - konfiguruje adresy apiUrl instytucji PUSH (symulator zewnętrznych systemów),
 *  - PRZYPISUJE KONFIGURACJE ADAPTERÓW (Faza 5): ZZM/MPWiK → REST_PUSH (API_KEY),
 *    EKOSYSTEM/SM/MPK → EMAIL, WRO-311 → Open311 GeoReport v2 (JSON, polling 1 min),
 *  - przypisuje kanały w regułach routingu (roads → ZDiUM PULL, greenery → ZZM PUSH,
 *    water → MPWiK PUSH, cleaning/waste-burning/parking/no-entry/transport → EMAIL).
 * Idempotentny — bezpieczny przy każdym starcie (kolumna unique name w departments).
 *
 * Sekrety adapterów szyfrowane AES-256-GCM; brak klucza (CREDENTIALS_AES_KEY_V1)
 * nie zatrzymuje startu — adapter powstaje bez sekretu (fallback na globalny
 * klucz wychodzący), co w demo odpowiada brakowi per-instytucyjnej autoryzacji.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class InstitutionSeedRunner implements ApplicationRunner {

    private final DepartmentRepository departmentRepository;
    private final RoutingRuleRepository routingRuleRepository;
    private final InstitutionIntegrationRepository integrationRepository;
    private final InstitutionCredentialsCipher credentialsCipher;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String SIMULATOR_INBOX_URL =
            "http://localhost:8080/external-simulator/institutions/%s/inbox";
    /** Faza 5: baza endpointu Open311 GeoReport v2 symulatora. */
    private static final String SIMULATOR_OPEN311_URL =
            "http://localhost:8080/external-simulator/institutions/%s/georeport/v2";

    /** Kategoria → kod instytucji (kanał zgodny z InstitutionChannels). */
    private static final Map<String, String> CATEGORY_INSTITUTION = Map.of(
            "roads", "ZDIUM",
            "greenery", "ZZM",
            "water", "MPWIK",
            "cleaning", "EKOSYSTEM",
            "waste-burning", "SM",
            "parking", "SM",
            "no-entry", "SM",
            "transport", "MPK"
    );

    @Override
    public void run(ApplicationArguments args) {
        for (InstitutionChannels.Spec spec : InstitutionChannels.ALL) {
            Department dept = departmentRepository.findByName(spec.fullName()).orElseGet(() -> {
                Department d = new Department();
                d.setName(spec.fullName());
                log.info("Seed: tworzę wydział instytucji {}", spec.code());
                return d;
            });
            if (dept.getEmail() == null || dept.getEmail().isBlank()) {
                dept.setEmail(spec.code().toLowerCase() + "@demo.aktywnyobywatel.pl");
            }
            boolean open311 = InstitutionChannels.WRO311.code().equals(spec.code());
            if (spec.channel() == InstitutionChannels.Channel.REST_PUSH) {
                dept.setApiUrl(open311
                        ? String.format(SIMULATOR_OPEN311_URL, spec.code().toLowerCase())
                        : String.format(SIMULATOR_INBOX_URL, spec.code().toLowerCase()));
            } else {
                // PULL: instytucja pobiera z naszego API; EMAIL: tylko kanał awaryjny
                dept.setApiUrl(null);
            }
            dept.setApiKeyHash(passwordEncoder.encode(spec.apiKey()));
            departmentRepository.save(dept);
            seedIntegration(dept, spec, open311);
        }

        for (var e : CATEGORY_INSTITUTION.entrySet()) {
            RoutingRule rule = routingRuleRepository.findByCategory(e.getKey()).orElseGet(() -> {
                RoutingRule r = new RoutingRule();
                r.setCategory(e.getKey());
                return r;
            });
            var specOpt = InstitutionChannels.byCode(e.getValue());
            if (specOpt.isPresent()) {
                rule.setDepartmentName(specOpt.get().fullName());
                rule.setChannel(specOpt.get().channel() == InstitutionChannels.Channel.EMAIL ? "email" : "api");
                routingRuleRepository.save(rule);
            }
        }
        log.info("Seed integracji S7 gotowy: {} instytucji, {} reguł kategorii",
                InstitutionChannels.ALL.size(), CATEGORY_INSTITUTION.size());
    }

    /** Faza 5: konfiguracja adaptera wychodzącego instytucji (idempotentna). */
    private void seedIntegration(Department dept, InstitutionChannels.Spec spec, boolean open311) {
        InstitutionIntegration cfg = integrationRepository.findByDepartmentId(dept.getId())
                .orElseGet(InstitutionIntegration::new);
        cfg.setDepartmentId(dept.getId());
        if (open311) {
            // Instytucja Open311 GeoReport v2: JSON, polling statusu co 1 minutę (demo)
            cfg.setAdapterType("OPEN311");
            cfg.setAuthType("API_KEY");
            cfg.setPayloadFormat("JSON");
            cfg.setPollEnabled(true);
            cfg.setPollIntervalMinutes(1);
        } else if (spec.channel() == InstitutionChannels.Channel.EMAIL) {
            cfg.setAdapterType("EMAIL");
            cfg.setAuthType("NONE");
            cfg.setPayloadFormat("JSON");
            cfg.setPollEnabled(false);
        } else {
            cfg.setAdapterType("REST_PUSH");
            cfg.setAuthType("API_KEY");
            cfg.setPayloadFormat("JSON");
            cfg.setPollEnabled(false);
        }
        cfg.setUpdatedAt(LocalDateTime.now());
        if (cfg.getCredentialsEnc() == null || cfg.getCredentialsEnc().isBlank()) {
            try {
                cfg.setCredentialsEnc(credentialsCipher.encrypt(
                        objectMapper.writeValueAsString(Map.of("apiKey", spec.apiKey()))));
            } catch (Exception e) {
                // Brak CREDENTIALS_AES_KEY_V1 w dev/demo — adapter bez sekretu
                // (pipeline użyje globalnego klucza wychodzącego)
                log.warn("Seed: nie zaszyfrowano sekretu instytucji {} (brak klucza AES?) — "
                        + "adapter bez per-instytucyjnego sekretu: {}", spec.code(), e.getMessage());
            }
        }
        integrationRepository.save(cfg);
    }
}
