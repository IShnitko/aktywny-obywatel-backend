package pl.edu.pwr.io.simulator;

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
import pl.edu.pwr.io.RoutingRule;
import pl.edu.pwr.io.RoutingRuleRepository;

import java.util.Map;

/**
 * Inicjalizacja środowiska demo integracji (scenariusz S7):
 *  - rejestruje klucze API instytucji (X-Api-Key → skrót BCrypt w departments.api_key_hash),
 *  - konfiguruje adresy apiUrl instytucji PUSH (symulator zewnętrznych systemów),
 *  - przypisuje kanały w regułach routingu (roads → ZDiUM PULL, greenery → ZZM PUSH,
 *    water → MPWiK PUSH, cleaning/waste-burning/parking/no-entry/transport → EMAIL).
 * Idempotentny — bezpieczny przy każdym starcie (kolumna unique name w departments).
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class InstitutionSeedRunner implements ApplicationRunner {

    private final DepartmentRepository departmentRepository;
    private final RoutingRuleRepository routingRuleRepository;
    private final PasswordEncoder passwordEncoder;

    private static final String SIMULATOR_INBOX_URL =
            "http://localhost:8080/external-simulator/institutions/%s/inbox";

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
            if (spec.channel() == InstitutionChannels.Channel.REST_PUSH) {
                dept.setApiUrl(String.format(SIMULATOR_INBOX_URL, spec.code().toLowerCase()));
            } else {
                // PULL: instytucja pobiera z naszego API; EMAIL: tylko kanał awaryjny
                dept.setApiUrl(null);
            }
            dept.setApiKeyHash(passwordEncoder.encode(spec.apiKey()));
            departmentRepository.save(dept);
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
}
