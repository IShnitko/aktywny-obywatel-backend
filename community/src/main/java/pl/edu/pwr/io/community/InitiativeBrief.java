package pl.edu.pwr.io.community;

import java.time.LocalDateTime;

/** Kompaktowa reprezentacja inicjatywy dla list i wyszukiwania (WF-73, WF-74). */
public record InitiativeBrief(Long id, Long complaintId, String title, LocalDateTime startsAt,
                              String state, Double lat, Double lon, String meetingPlace,
                              int minParticipants, Integer maxParticipants) {}
