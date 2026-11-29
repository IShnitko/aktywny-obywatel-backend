package pl.edu.pwr.io.events;

public record ComplaintRoutedEvent(
        Long complaintId,
        String departmentName,
        String departmentEmail,
        String departmentCode,
        boolean pushSucceeded
) {
    public ComplaintRoutedEvent(Long complaintId, String departmentName, String departmentEmail, String departmentCode) {
        this(complaintId, departmentName, departmentEmail, departmentCode, false);
    }
}
