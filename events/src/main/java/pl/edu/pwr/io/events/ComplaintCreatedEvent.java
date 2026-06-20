package pl.edu.pwr.io.events;

public record ComplaintCreatedEvent(
        Long complaintId,
        String category,
        String address,
        boolean urgent
) {}
