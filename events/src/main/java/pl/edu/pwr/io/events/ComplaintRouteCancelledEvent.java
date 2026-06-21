package pl.edu.pwr.io.events;

public record ComplaintRouteCancelledEvent(
        Long complaintId,
        String oldDepartmentName,
        String oldDepartmentEmail
) {
}
