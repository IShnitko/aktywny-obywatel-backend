package pl.edu.pwr.io.events;

public record ComplaintCreatedEvent(
        Long complaintId,
        Long authorId,
        String category,
        String address,
        boolean urgent
) {}
