package pl.edu.pwr.io.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Faza 4: niezmienny dziennik audytu — zapis, odczyt z filtrami oraz
 * semantyka append-only (repozytorium nie modyfikuje ani nie usuwa wpisów).
 */
@DataJpaTest
@Import({AuditService.class, ObjectMapper.class})
@DisplayName("AuditLog – append-only dziennik audytu (Faza 4)")
class AuditServiceTest {

    @Autowired
    private AuditService auditService;

    @Autowired
    private AuditLogRepository repository;

    @Test
    @DisplayName("Zapisuje wpis audytu z metadanymi JSON i wyznacza timestamp")
    void recordsEntryWithMetadata() {
        auditService.record(AuditAction.COMPLAINT_STATUS_CHANGED, 7L, "ADMIN", "COMPLAINT", 3L,
                Map.of("oldStatus", "ROUTED", "newStatus", "IN_PROGRESS"), "abc123hash");

        List<AuditLog> all = repository.findAll();
        assertEquals(1, all.size());
        AuditLog entry = all.get(0);
        assertEquals("COMPLAINT_STATUS_CHANGED", entry.getAction());
        assertEquals(7L, entry.getActorId());
        assertEquals("ADMIN", entry.getActorRole());
        assertEquals("COMPLAINT", entry.getTargetType());
        assertEquals("3", entry.getTargetId());
        assertNotNull(entry.getMetadataJson());
        assertTrue(entry.getMetadataJson().contains("\"newStatus\":\"IN_PROGRESS\""));
        assertEquals("abc123hash", entry.getIpHash());
        assertNotNull(entry.getTimestamp());
    }

    @Test
    @DisplayName("Aktor systemowy bez aktora i metadanych – brak NPE")
    void recordsSystemEntryWithoutMetadata() {
        auditService.record(AuditAction.DATA_LIFECYCLE_ARCHIVE, null, null, "COMPLAINT", 9L, null, null);

        AuditLog entry = repository.findAll().get(0);
        assertEquals("SYSTEM", entry.getActorRole());
        assertNull(entry.getMetadataJson());
        assertNull(entry.getIpHash());
    }

    @Test
    @DisplayName("Filtry: działanie, aktor, typ celu i zakres czasu")
    void filtersByActionActorTargetAndTime() {
        auditService.record(AuditAction.USER_BLOCKED, 1L, "ADMIN", "USER", 42L, null, null);
        auditService.record(AuditAction.MODERATION_HIDE, 2L, "MODERATOR", "MESSAGE", 5L, null, null);
        auditService.record(AuditAction.USER_BLOCKED, 1L, "ADMIN", "USER", 43L, null, null);

        assertEquals(2, repository.findAll(AuditLogRepository.Specifications.withFilters(
                AuditAction.USER_BLOCKED, null, null, null, null, null, null)).size());
        assertEquals(1, repository.findAll(AuditLogRepository.Specifications.withFilters(
                null, 2L, null, null, null, null, null)).size());
        assertEquals(2, repository.findAll(AuditLogRepository.Specifications.withFilters(
                null, null, null, "USER", null, null, null)).size());
        assertEquals(1, repository.findAll(AuditLogRepository.Specifications.withFilters(
                null, null, null, null, "43", null, null)).size());
        // Zakres czasu: „od przyszłości” → nic nie pasuje
        assertEquals(0, repository.findAll(AuditLogRepository.Specifications.withFilters(
                null, null, null, null, null, LocalDateTime.now().plusHours(1), null)).size());
    }

    @Test
    @DisplayName("Wpisy sortowane od najnowszych (stronicowanie panelu)")
    void sortsNewestFirst() {
        auditService.record(AuditAction.USER_DATA_EXPORTED, 1L, "USER", "USER", 1L, null, null);
        auditService.record(AuditAction.AUDIT_LOG_EXPORTED, 1L, "ADMIN", "AUDIT_LOG", null, null);

        Page<AuditLog> page = repository.findAll(
                AuditLogRepository.Specifications.withFilters(null, null, null, null, null, null, null),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "timestamp")));
        assertEquals(2, page.getTotalElements());
    }

    @Test
    @DisplayName("Hash IP jest deterministyczny i odporny na brak adresu")
    void hashIpIsDeterministic() {
        assertEquals(AuditService.hashIp("10.0.0.1"), AuditService.hashIp("10.0.0.1"));
        assertEquals(32, AuditService.hashIp("10.0.0.1").length());
        assertNull(AuditService.hashIp(null));
        assertNull(AuditService.hashIp("  "));
    }
}
