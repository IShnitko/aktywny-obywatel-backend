package pl.edu.pwr.io.events;

/**
 * Publikowane gdy status zgłoszenia zostaje zmieniony przez urząd
 * (np. potwierdzenie przyjęcia lub rozwiązanie).
 */
public record ComplaintStatusChangedEvent(
        Long complaintId,
        String newStatus,
        String departmentCode,
        String departmentEmail,
        String comment
) {}
