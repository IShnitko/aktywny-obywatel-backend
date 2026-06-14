package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane załącznika pliku")
public record FileAttachmentDto(
        @Schema(description = "ID załącznika", example = "1")
        Long id,
        @Schema(description = "Nazwa pliku", example = "zdjecie_dziury.jpg")
        String fileName,
        @Schema(description = "Ścieżka w MinIO", example = "complaints/1/zdjecie_dziury.jpg")
        String minioPath,
        @Schema(description = "Typ MIME pliku", example = "image/jpeg")
        String contentType,
        @Schema(description = "Rozmiar pliku w bajtach", example = "1048576")
        Long fileSize,
        @Schema(description = "Data przesłania", example = "2026-06-14T12:00:00")
        String uploadedAt
) {}
