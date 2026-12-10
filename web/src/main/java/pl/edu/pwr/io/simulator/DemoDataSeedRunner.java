package pl.edu.pwr.io.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.AddressData;
import pl.edu.pwr.io.AuthService;
import pl.edu.pwr.io.Complaint;
import pl.edu.pwr.io.ComplaintRepository;
import pl.edu.pwr.io.ComplaintStatus;
import pl.edu.pwr.io.RegisterUserRequestDto;
import pl.edu.pwr.io.user.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Dane demo (tylko dev/demo): zwykły zweryfikowany użytkownik testowy + kilku
 * mieszkańców i przykładowe zgłoszenia. Włączane WYŁĄCZNIE flagą
 * app.seed.demo-data=true (docker-compose.yaml), nigdy w profilu prod.
 * Idempotentne — konta tworzone są przez ten sam AuthService co rejestracja
 * (BCrypt, zgody RODO), a weryfikacja e-mail jest wykonywana automatycznie.
 */
@Component
@Profile("!test & !prod")
@ConditionalOnProperty(name = "app.seed.demo-data", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class DemoDataSeedRunner implements ApplicationRunner {

    static final String TEST_EMAIL = "test.user@aktywnyobywatel.pl";
    static final String DEMO_PASSWORD = "TestoweHaslo1!";

    private record DemoUser(String email, String phone, String first, String last, String role) {
        DemoUser(String email, String phone, String first, String last) {
            this(email, phone, first, last, "USER");
        }
    }

    private record DemoComplaint(String title, String category, ComplaintStatus status, String description,
                                 String street, String house, String postalCode,
                                 double lat, double lon, int daysAgo, boolean urgent) {}

    private static final List<DemoUser> USERS = List.of(
            new DemoUser(TEST_EMAIL, "+48500100200", "Jan", "Testowy"),
            new DemoUser("anna.demo@aktywnyobywatel.pl", "+48500100201", "Anna", "Kowalska"),
            new DemoUser("piotr.demo@aktywnyobywatel.pl", "+48500100202", "Piotr", "Nowak"),
            new DemoUser("maria.demo@aktywnyobywatel.pl", "+48500100203", "Maria", "Wiśniewska"),
            new DemoUser("admin.demo@aktywnyobywatel.pl", "+48500100210", "Adam", "Administrator", "ADMIN"),
            new DemoUser("moder.demo@aktywnyobywatel.pl", "+48500100211", "Monika", "Moderator", "MODERATOR"));

    private static final List<DemoComplaint> COMPLAINTS = List.of(
            new DemoComplaint("Dziura w jezdni na ul. Legnickiej", "roads", ComplaintStatus.NEW,
                    "Głęboka dziura na prawym pasie, ryzyko uszkodzenia opon.",
                    "Legnicka", "48", "54-202", 51.1197, 16.9830, 1, true),
            new DemoComplaint("Zepsuta latarnia przy parku Szczytnickim", "roads", ComplaintStatus.ROUTED,
                    "Latarnia nie świeci od tygodnia, wieczorem jest bardzo ciemno.",
                    "Mickiewicza", "10", "50-412", 51.1118, 17.0820, 3, false),
            new DemoComplaint("Przepełnione kosze na Rynku", "cleaning", ComplaintStatus.IN_PROGRESS,
                    "Kosze są przepełnione, śmieci wysypują się na chodnik.",
                    "Rynek", "1", "50-101", 51.1099, 17.0326, 5, false),
            new DemoComplaint("Połamane drzewo nad chodnikiem", "greenery", ComplaintStatus.NEW,
                    "Duża gałąź zwisa nad chodnikiem i zagraża przechodniom.",
                    "Grabiszyńska", "120", "53-503", 51.0975, 16.9987, 2, true),
            new DemoComplaint("Wyciek wody z hydrantu", "water", ComplaintStatus.RESOLVED,
                    "Z hydrantu cieknie woda, na ulicy tworzy się kałuża.",
                    "Pułaskiego", "7", "50-446", 51.1241, 17.0410, 12, false),
            new DemoComplaint("Samochody na chodniku przy szkole", "parking", ComplaintStatus.ROUTED,
                    "Auta parkują na chodniku, dzieci muszą iść jezdnią.",
                    "Kamienna", "33", "50-544", 51.0968, 17.0291, 4, false),
            new DemoComplaint("Zniszczona wiata przystankowa", "transport", ComplaintStatus.IN_PROGRESS,
                    "Wiata ma wybitą szybę i nie chroni przed deszczem.",
                    "Borowska", "99", "50-558", 51.0889, 17.0173, 7, false),
            new DemoComplaint("Dzikie wysypisko śmieci przy torach", "cleaning", ComplaintStatus.NEW,
                    "Ktoś porzucił gruz i stare meble przy torach.",
                    "Strzegomska", "15", "53-611", 51.1130, 16.9770, 0, false),
            new DemoComplaint("Wywrócona ławka w parku Tołpy", "greenery", ComplaintStatus.RESOLVED,
                    "Ławka jest przewrócona i wymaga naprawy.",
                    "Park Tołpy", "1", "50-305", 51.1166, 17.0615, 20, false),
            new DemoComplaint("Zapadnięty właz na skrzyżowaniu", "roads", ComplaintStatus.ROUTED,
                    "Właz studzienki jest zapadnięty, samochody mocno podskakują.",
                    "Krucza", "22", "50-311", 51.0932, 17.0390, 6, true));

    private final AuthService authService;
    private final UserRepository userRepository;
    private final ComplaintRepository complaintRepository;

    @Override
    public void run(ApplicationArguments args) {
        for (DemoUser u : USERS) {
            if (userRepository.existsByEmail(u.email())) {
                continue;
            }
            var registered = authService.register(new RegisterUserRequestDto(
                    u.email(), u.phone(), DEMO_PASSWORD, u.first(), u.last()));
            authService.verify(registered.verificationToken());
            if (!"USER".equals(u.role())) {
                var user = userRepository.findById(registered.userId()).orElseThrow();
                user.setAdmin("ADMIN".equals(u.role()));
                user.setModerator("MODERATOR".equals(u.role()));
                userRepository.save(user);
            }
            log.info("Demo: utworzono zweryfikowane konto {} ({})", u.email(), u.role());
        }

        for (int i = 0; i < COMPLAINTS.size(); i++) {
            DemoUser author = USERS.get(i % 4);
            Long userId = userRepository.findByEmail(author.email()).orElseThrow().getId();
            DemoComplaint c = COMPLAINTS.get(i);
            long osmId = 9_000_000L + i;
            boolean exists = complaintRepository.findByUserId(userId).stream()
                    .anyMatch(x -> c.title().equals(x.getTitle()));
            if (!exists) {
                saveComplaint(c, userId, osmId);
            }
        }
        log.info("Demo: dane przykładowe gotowe (użytkownik testowy: {})", TEST_EMAIL);
    }

    private void saveComplaint(DemoComplaint c, Long userId, long osmId) {
        Complaint complaint = new Complaint();
        complaint.setTitle(c.title());
        complaint.setCategory(c.category());
        complaint.setDescription(c.description());
        complaint.setStatus(c.status());
        complaint.setUrgent(c.urgent());
        complaint.setUserId(userId);
        complaint.setViewCount(10 + (int) (osmId % 40));
        complaint.setAddress(new AddressData(c.street() + " " + c.house() + ", Wrocław",
                c.lat(), c.lon(), osmId, c.street(), c.house(), "Wrocław", c.postalCode(), "Polska"));
        complaint = complaintRepository.save(complaint);
        // @PrePersist ustawia czas na "teraz" — cofamy go, by lista wyglądała realistycznie
        LocalDateTime created = LocalDateTime.now().minusDays(c.daysAgo());
        complaint.setCreatedAt(created);
        complaintRepository.save(complaint);
    }
}
