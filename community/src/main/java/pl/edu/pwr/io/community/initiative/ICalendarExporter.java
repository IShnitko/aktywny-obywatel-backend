package pl.edu.pwr.io.community.initiative;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Eksport terminu inicjatywy do kalendarza iCalendar (WF-64).
 */
public final class ICalendarExporter {

    private static final DateTimeFormatter UTC = DateTimeFormatter
            .ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneId.of("UTC"));

    private ICalendarExporter() {
    }

    public static String export(Initiative initiative) {
        LocalDateTime start = initiative.getStartsAt();
        LocalDateTime end = start.plusMinutes(
                initiative.getDurationMinutes() == null ? 120 : initiative.getDurationMinutes());
        String location = initiative.getMeetingPlace() == null ? "" : initiative.getMeetingPlace();
        String description = initiative.getDescription() == null ? "" : initiative.getDescription();

        return String.join("\r\n",
                "BEGIN:VCALENDAR",
                "VERSION:2.0",
                "PRODID:-//Aktywny Obywatel//Inicjatywa//PL",
                "CALSCALE:GREGORIAN",
                "BEGIN:VEVENT",
                "UID:initiative-" + initiative.getId() + "@aktywnyobywatel.pl",
                "DTSTAMP:" + UTC.format(LocalDateTime.now().atZone(ZoneId.systemDefault()).toLocalDateTime()),
                "DTSTART:" + UTC.format(start.atZone(ZoneId.systemDefault()).toLocalDateTime()),
                "DTEND:" + UTC.format(end.atZone(ZoneId.systemDefault()).toLocalDateTime()),
                "SUMMARY:" + escape(initiative.getTitle()),
                "DESCRIPTION:" + escape(description),
                "LOCATION:" + escape(location),
                "END:VEVENT",
                "END:VCALENDAR",
                "");
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n");
    }
}
