package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.storage.AttachmentStorage;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cykl życia danych zgłoszeń (Faza 4, RODO — ograniczenie retencji, art. 5(1)(e)):
 *  1. ARCHIWIZACJA: zgłoszenia RESOLVED, do których nic nie zmieniano od
 *     data-lifecycle.archive-resolved-after-days (domyślnie 30), przechodzą
 *     w stan ARCHIVED + archived_at (idempotentne: flaga archived);
 *  2. ANONIMIZACJA/PURGE: zgłoszenia zarchiwizowane dłużej niż
 *     data-lifecycle.purge-archived-after-days (domyślnie 365) tracą treść
 *     i powiązanie z autorem, a ich pliki są usuwane z AttachmentStorage
 *     (MinIO / dysk lokalny).
 *
 * Obie fazy są idempotentne (działają wyłącznie na rekordach niespełniających
 * jeszcze flagi/progu) i rejestrowane w niezmiennym dzienniku audytu.
 * Harmonogram: data-lifecycle.cron (domyślnie 03:00 codziennie).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ComplaintLifecycleService {

    private final ComplaintRepository repository;
    private final FileAttachmentRepository attachments;
    private final AttachmentStorage storage;
    private final AuditService audit;

    @Value("${data-lifecycle.archive-resolved-after-days:30}")
    private int archiveAfterDays;

    @Value("${data-lifecycle.purge-archived-after-days:365}")
    private int purgeAfterDays;

    /* ===================== Archiwizacja RESOLVED ===================== */

    /** Arkivuje RESOLVED starsze niż próg. Zwraca liczbę zarchiwizowanych zgłoszeń. */
    @Transactional
    public int archiveResolvedComplaints() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(archiveAfterDays);
        List<Complaint> stale = repository.findByStatusAndArchivedFalseAndUpdatedAtBefore(
                ComplaintStatus.RESOLVED, cutoff);

        int archived = 0;
        for (Complaint complaint : stale) {
            complaint.setArchived(true);
            complaint.setArchivedAt(LocalDateTime.now());
            repository.save(complaint);
            audit.record(AuditAction.DATA_LIFECYCLE_ARCHIVE, null, "SYSTEM", "COMPLAINT",
                    complaint.getId(), Map.of(
                            "reason", "RESOLVED_RETENTION",
                            "resolvedDays", archiveAfterDays,
                            "lastStatusChange", String.valueOf(complaint.getUpdatedAt())),
                    null);
            archived++;
        }
        if (archived > 0) {
            log.info("Archiwizacja retencji: {} zgłoszeń RESOLVED (próg {} dni)", archived, archiveAfterDays);
        }
        return archived;
    }

    /* ===================== Purge danych archiwalnych ===================== */

    /**
     * Anonimizuje zgłoszenia zarchiwizowane dłużej niż próg (365 dni): usuwa treść,
     * adres i powiązanie z autorem oraz pliki z magazynu. Zwraca liczbę przetworzonych.
     */
    @Transactional
    public int purgeExpiredArchives() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(purgeAfterDays);
        List<Complaint> expired = repository.findByArchivedTrueAndArchivedAtBefore(cutoff);

        int purged = 0;
        for (Complaint complaint : expired) {
            int filesRemoved = removeAttachmentFiles(complaint.getId());

            complaint.setTitle("Zgłoszenie zarchiwizowane (retencja danych)");
            complaint.setDescription(null);
            complaint.setAddress(null);
            complaint.setUserId(null);
            complaint.setStatus(ComplaintStatus.ARCHIVED);
            repository.save(complaint);

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("reason", "ARCHIVE_RETENTION_EXPIRED");
            metadata.put("retentionDays", purgeAfterDays);
            metadata.put("archivedAt", String.valueOf(complaint.getArchivedAt()));
            metadata.put("attachmentFilesRemoved", filesRemoved);
            audit.record(AuditAction.DATA_LIFECYCLE_PURGE, null, "SYSTEM", "COMPLAINT",
                    complaint.getId(), metadata, null);
            purged++;
        }
        if (purged > 0) {
            log.info("Retencja archiwum: zanonimizowano {} zgłoszeń (próg {} dni)", purged, purgeAfterDays);
        }
        return purged;
    }

    /** Usuwa pliki załączników zgłoszenia z magazynu + rekordy z bazy. */
    private int removeAttachmentFiles(Long complaintId) {
        List<FileAttachment> files = attachments.findByComplaintId(complaintId);
        for (FileAttachment file : files) {
            storage.remove(file.getMinioPath());
            attachments.delete(file);
        }
        return files.size();
    }

    /* ===================== Harmonogram ===================== */

    @Scheduled(cron = "${data-lifecycle.cron:0 0 3 * * *}")
    public void runLifecycle() {
        try {
            archiveResolvedComplaints();
        } catch (RuntimeException ex) {
            log.error("Archiwizacja zgłoszeń RESOLVED nie powiodła się", ex);
        }
        try {
            purgeExpiredArchives();
        } catch (RuntimeException ex) {
            log.error("Anonimizacja archiwum zgłoszeń nie powiodła się", ex);
        }
    }
}
