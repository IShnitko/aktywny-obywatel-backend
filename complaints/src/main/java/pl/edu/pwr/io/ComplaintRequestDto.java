package pl.edu.pwr.io;

public record ComplaintRequestDto(
         String title,
         String address,
         String category,
         String description
) {}
