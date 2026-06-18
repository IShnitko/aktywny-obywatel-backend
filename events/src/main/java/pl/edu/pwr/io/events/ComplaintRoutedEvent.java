package pl.edu.pwr.io.events;

public record ComplaintRoutedEvent(
        Long complaintId,
        String departmentName,
        String departmentEmail,
        String departmentCode
) {}
