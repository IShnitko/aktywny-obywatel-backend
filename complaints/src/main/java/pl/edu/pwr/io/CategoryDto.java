package pl.edu.pwr.io;

import java.util.List;
import java.util.Map;

/**
 * Kategoria zgłoszenia w kształcie oczekiwanym przez frontend
 * (GET /api/complaints/categories).
 */
public record CategoryDto(
        String id,
        String label,
        String color,
        String email,
        List<String> topics,
        Map<String, String> topicEmails,
        String disclaimer
) {}
