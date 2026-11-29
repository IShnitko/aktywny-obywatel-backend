package pl.edu.pwr.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.storage.AttachmentStorage;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Retencja danych zgłoszeń (Faza 4, RODO): archiwizacja RESOLVED po progu
 * oraz anonimizacja archiwum z usunięciem plików z magazynu (idempotentność).
 */
@DisplayName("ComplaintLifecycleService – retencja danych (Faza 4)")
class ComplaintLifecycleServiceTest {

    private ComplaintRepository repository;
    private FileAttachmentRepository attachments;
    private AttachmentStorage storage;
    private AuditService audit;
    private ComplaintLifecycleService service;

    @BeforeEach
    void setUp() {
        repository = mock(ComplaintRepository.class);
        attachments = mock(FileAttachmentRepository.class);
        storage = mock(AttachmentStorage.class);
        audit = mock(AuditService.class);
        service = new ComplaintLifecycleService(repository, attachments, storage, audit);
        ReflectionTestUtils.setField(service, "archiveAfterDays", 30);
        ReflectionTestUtils.setField(service, "purgeAfterDays", 365);
    }

    private Complaint resolvedOld() {
        Complaint complaint = new Complaint();
        complaint.setId(1L);
        complaint.setTitle("Barierka na Moście Zwierzynieckim");
        complaint.setDescription("Uszkodzona barierka zagraża pieszym");
        complaint.setAddress(new AddressData("Most Zwierzyniecki 1, Wrocław", 51.10, 17.05, 1L,
                "Mostowa", "1", "Wrocław", "50-001", "Poland"));
        complaint.setUserId(7L);
        complaint.setStatus(ComplaintStatus.RESOLVED);
        complaint.setUpdatedAt(LocalDateTime.now().minusDays(45));
        return complaint;
    }

    @Test
    @DisplayName("Archiwizacja: RESOLVED starsze niż 30 dni → archived=true + audyt")
    void archivesResolvedComplaintsPastThreshold() {
        Complaint complaint = resolvedOld();
        when(repository.findByStatusAndArchivedFalseAndUpdatedAtBefore(
                eq(ComplaintStatus.RESOLVED), any(LocalDateTime.class)))
                .thenReturn(List.of(complaint));

        int archived = service.archiveResolvedComplaints();

        assertEquals(1, archived);
        assertTrue(complaint.isArchived());
        assertNotNull(complaint.getArchivedAt());
        verify(repository).save(complaint);
        verify(audit).record(eq(AuditAction.DATA_LIFECYCLE_ARCHIVE), eq(null), eq("SYSTEM"),
                eq("COMPLAINT"), eq(1L), any(), eq(null));
    }

    @Test
    @DisplayName("Archiwizacja jest idempotentna: pusty wynik → 0 i brak audytu")
    void archivingIsIdempotent() {
        when(repository.findByStatusAndArchivedFalseAndUpdatedAtBefore(
                eq(ComplaintStatus.RESOLVED), any(LocalDateTime.class)))
                .thenReturn(List.of());

        assertEquals(0, service.archiveResolvedComplaints());
        verify(audit, never()).record(any(), any(), any(), any(), any(Long.class), any(), any());
    }

    @Test
    @DisplayName("Purge: anonimizacja danych + usunięcie plików z magazynu + audyt")
    void purgesExpiredArchiveWithAttachmentFiles() {
        Complaint complaint = resolvedOld();
        complaint.setArchived(true);
        complaint.setArchivedAt(LocalDateTime.now().minusDays(400));
        FileAttachment photo = new FileAttachment();
        photo.setId(11L);
        photo.setMinioPath("complaint-1/foto.jpg");
        when(repository.findByArchivedTrueAndArchivedAtBefore(any(LocalDateTime.class)))
                .thenReturn(List.of(complaint));
        when(attachments.findByComplaintId(1L)).thenReturn(List.of(photo));

        int purged = service.purgeExpiredArchives();

        assertEquals(1, purged);
        // PII i treść usunięte
        assertEquals("Zgłoszenie zarchiwizowane (retencja danych)", complaint.getTitle());
        assertNull(complaint.getDescription());
        assertNull(complaint.getAddress());
        assertNull(complaint.getUserId());
        assertEquals(ComplaintStatus.ARCHIVED, complaint.getStatus());
        // Plik usunięty z magazynu + rekord z bazy
        verify(storage).remove("complaint-1/foto.jpg");
        verify(attachments).delete(photo);
        verify(audit).record(eq(AuditAction.DATA_LIFECYCLE_PURGE), eq(null), eq("SYSTEM"),
                eq("COMPLAINT"), eq(1L), any(), eq(null));
    }

    @Test
    @DisplayName("Purge nie dotyka świeżego archiwum (idempotentność)")
    void purgeIsIdempotent() {
        when(repository.findByArchivedTrueAndArchivedAtBefore(any(LocalDateTime.class)))
                .thenReturn(List.of());

        assertEquals(0, service.purgeExpiredArchives());
        verify(storage, never()).remove(anyString());
        verify(audit, never()).record(any(), any(), any(), any(), any(Long.class), any(), any());
    }
}
