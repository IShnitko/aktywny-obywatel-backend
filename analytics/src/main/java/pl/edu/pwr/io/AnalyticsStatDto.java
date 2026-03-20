package pl.edu.pwr.io;

public record AnalyticsStatDto(
        String category,
        Long totalComplaints,
        Long totalRouted
) {}
