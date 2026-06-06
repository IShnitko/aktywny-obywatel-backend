package pl.edu.pwr.io;

import java.time.LocalDateTime;

public record ComplaintResponseDto(
        Long id,
        String title,
        String address,
        String category,
        String description,
        ComplaintStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    // Convenience constructor for minimal response
    public ComplaintResponseDto(Long id, ComplaintStatus status) {
        this(id, null, null, null, null, status, null, null);
    }
}
