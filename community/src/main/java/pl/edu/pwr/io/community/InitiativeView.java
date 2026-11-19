package pl.edu.pwr.io.community;

import java.time.LocalDateTime;

/** Pełna reprezentacja inicjatywy dla API (WF-52…WF-60). */
public record InitiativeView(Long id, Long complaintId, Long organizerId, String title,
                             String description, LocalDateTime startsAt, Integer durationMinutes,
                             Double lat, Double lon, String meetingPlace,
                             int minParticipants, Integer maxParticipants, String state,
                             LocalDateTime createdAt) {}
