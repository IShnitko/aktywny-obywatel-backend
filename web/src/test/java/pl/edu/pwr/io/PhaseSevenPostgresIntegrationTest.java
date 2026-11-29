package pl.edu.pwr.io;

import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import pl.edu.pwr.io.user.AuditLogRepository;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.user.UserProfile;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@Transactional
class PhaseSevenPostgresIntegrationTest {
    private static final String MINIO_USER = "test";
    private static final String MINIO_PASSWORD = "test-secret";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    @Container
    static final GenericContainer<?> MINIO = new GenericContainer<>(
            DockerImageName.parse("minio/minio:RELEASE.2024-12-18T13-15-44Z"))
            .withEnv("MINIO_ROOT_USER", MINIO_USER)
            .withEnv("MINIO_ROOT_PASSWORD", MINIO_PASSWORD)
            .withCommand("server /data --console-address :9001")
            .withExposedPorts(9000);

    @DynamicPropertySource
    static void registerInfrastructureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("minio.url", () -> "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000));
        registry.add("minio.access-key", () -> MINIO_USER);
        registry.add("minio.secret-key", () -> MINIO_PASSWORD);
    }

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private AccountPrivacyService accountPrivacyService;

    @Autowired
    private ComplaintRepository complaintRepository;

    @Autowired
    private ComplaintHistoryRepository complaintHistoryRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void appliesAllFlywayMigrationsAndCreatesPostgresPartialUniqueIndex() {
        assertEquals(20, flyway.info().applied().length);

        String indexDefinition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_users_active_email'",
                String.class);
        assertNotNull(indexDefinition);
        assertTrue(indexDefinition.toLowerCase().contains("where (anonymized_at is null)"));
    }

    @Test
    void partialIndexRejectsDuplicateActiveEmails() {
        insertUser("duplicate@example.test", "phone-hash-1", null);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertUser("duplicate@example.test", "phone-hash-2", null));
    }

    @Test
    void partialIndexAllowsRepeatedEmailOnlyForAnonymizedRows() {
        insertUser("anonymized@example.test", "anonymous-phone-1", java.time.Instant.now());
        insertUser("anonymized@example.test", "anonymous-phone-2", java.time.Instant.now());

        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = 'anonymized@example.test'", Integer.class));
    }

    @Test
    void anonymizesUserDataAndWritesAuditRecord() {
        User user = new User();
        user.setEmail("person@example.test");
        user.setPhoneNumberHash("original-phone-hash");
        user.setPasswordHash("old-password-hash");
        user.setFirstName("Jan");
        user.setLastName("Kowalski");
        user.setVerified(true);

        UserProfile profile = new UserProfile();
        profile.setEncryptedData(new byte[]{1, 2, 3});
        user.setUserProfile(profile);
        User saved = userRepository.saveAndFlush(user);

        Complaint complaint = new Complaint();
        complaint.setTitle("User report");
        complaint.setCategory("roads");
        complaint.setDescription("Privacy test");
        complaint.setUserId(saved.getId());
        Complaint savedComplaint = complaintRepository.saveAndFlush(complaint);
        ComplaintHistory history = new ComplaintHistory();
        history.setComplaint(savedComplaint);
        history.setChangerId(saved.getId());
        history.setSource("USER");
        history.setNewStatus(ComplaintStatus.NEW);
        complaintHistoryRepository.saveAndFlush(history);

        accountPrivacyService.anonymizeByEmail(saved.getEmail());
        entityManager.clear();

        User anonymized = userRepository.findById(saved.getId()).orElseThrow();
        assertNotNull(anonymized.getAnonymizedAt());
        assertEquals("anonymized-" + saved.getId() + "@anonymized.invalid", anonymized.getEmail());
        assertNull(anonymized.getFirstName());
        assertNull(anonymized.getLastName());
        assertNull(anonymized.getUserProfile());
        assertFalse(anonymized.isVerified());
        assertNotEquals("old-password-hash", anonymized.getPasswordHash());
        assertEquals(1, auditLogRepository.findBySubjectIdOrderByOccurredAtDesc(saved.getId()).size());
        assertNull(complaintRepository.findById(savedComplaint.getId()).orElseThrow().getUserId());
        assertNull(complaintHistoryRepository.findByComplaintIdOrderByCreatedAtDesc(savedComplaint.getId())
                .get(0).getChangerId());
    }

    @Test
    void staleComplaintUpdateReturnsConflict() {
        Complaint complaint = new Complaint();
        complaint.setTitle("Concurrent update");
        complaint.setCategory("roads");
        complaint.setDescription("Version check");
        Complaint saved = complaintRepository.saveAndFlush(complaint);

        Complaint first = complaintRepository.findById(saved.getId()).orElseThrow();
        entityManager.clear();
        Complaint stale = complaintRepository.findById(saved.getId()).orElseThrow();

        first.setTitle("First writer");
        complaintRepository.saveAndFlush(first);
        stale.setTitle("Stale writer");

        assertThrows(ObjectOptimisticLockingFailureException.class,
                () -> complaintRepository.saveAndFlush(stale));

        var response = new pl.edu.pwr.io.GlobalExceptionHandler()
                .handleOptimisticLock(new ObjectOptimisticLockingFailureException(Complaint.class, saved.getId()));
        assertEquals(409, response.getStatusCode().value());
    }

    private void insertUser(String email, String phoneHash, java.time.Instant anonymizedAt) {
        jdbcTemplate.update(
                "INSERT INTO users (email, phone_number_hash, password_hash, is_verified, is_admin, anonymized_at) " +
                        "VALUES (?, ?, ?, FALSE, FALSE, ?)",
                email,
                phoneHash,
                "test-password",
                anonymizedAt == null ? null : java.sql.Timestamp.from(anonymizedAt));
    }
}
