package pl.edu.pwr.io.community;

import java.time.LocalDateTime;

/** Wpis dziennika moderacji – reprezentacja API (WF-79). */
public record ModerationActionDto(Long id, Long moderatorId, String action,
                                  String targetType, Long targetId, String reason,
                                  LocalDateTime performedAt) {}
