import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import pl.edu.pwr.io.Main;

public class ModularityTest {
    @Test
    void verifyModularStructure() {
        ApplicationModules modules = ApplicationModules.of(Main.class);
        modules.verify();
    }
}
