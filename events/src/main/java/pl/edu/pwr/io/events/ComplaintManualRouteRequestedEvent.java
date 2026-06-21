package pl.edu.pwr.io.events;

public record ComplaintManualRouteRequestedEvent(
        Long complaintId,
        String category,
        String addressDisplayName,
        boolean urgent,
        String departmentName,
        String oldDepartmentName
) {
}
