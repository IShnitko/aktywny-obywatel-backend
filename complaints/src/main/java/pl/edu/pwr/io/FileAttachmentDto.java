package pl.edu.pwr.io;

public record FileAttachmentDto(
        Long id,
        String fileName,
        String minioPath,
        String contentType,
        Long fileSize,
        String uploadedAt
) {}

