package pl.edu.pwr.io.common;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;

/**
 * Testowy bootstrap modułu common (wymagany przez @DataJpaTest):
 * skanowanie encji i repozytoriów ograniczone do wspólnego modułu.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@EntityScan(basePackages = "pl.edu.pwr.io.common")
public class TestBoot {
}
