package pl.edu.pwr.io.community;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Parametry modułu community odczytywane w czasie działania (WF-81, WNF-46).
 * Wartości domyślne pochodzą z konfiguracji, nadpisania są przechowywane w bazie
 * (tabela community_config), dzięki czemu administrator zmienia je bez ponownego wdrożenia.
 */
public record CommunityParams(
        long consultationDurationHours,
        long consultationQuorum,
        long consultationApprovalPercent,
        long initiativeMinLeadHours,
        long initiativeMaxLeadDays,
        long initiativeDefaultMinParticipants,
        long limitMessagesPerMinute,
        long limitInitiativesPerWeek,
        long limitReportsPerDay,
        long reminderLeadHours,
        String safetyRulesVersion,
        boolean requireIdentityVerifiedVotes,
        boolean requireIdentityVerifiedInitiatives
) {

    public static CommunityParams defaults() {
        return new CommunityParams(
                72, 5, 60,
                24, 60, 4,
                10, 3, 20,
                24, "1.0",
                false, false);
    }

    public static CommunityParams fromMap(Map<String, String> overrides) {
        CommunityParams defaults = defaults();
        Map<String, String> o = overrides == null ? Map.of() : overrides;
        return new CommunityParams(
                parse(o, "consultationDurationHours", defaults.consultationDurationHours()),
                parse(o, "consultationQuorum", defaults.consultationQuorum()),
                parse(o, "consultationApprovalPercent", defaults.consultationApprovalPercent()),
                parse(o, "initiativeMinLeadHours", defaults.initiativeMinLeadHours()),
                parse(o, "initiativeMaxLeadDays", defaults.initiativeMaxLeadDays()),
                parse(o, "initiativeDefaultMinParticipants", defaults.initiativeDefaultMinParticipants()),
                parse(o, "limitMessagesPerMinute", defaults.limitMessagesPerMinute()),
                parse(o, "limitInitiativesPerWeek", defaults.limitInitiativesPerWeek()),
                parse(o, "limitReportsPerDay", defaults.limitReportsPerDay()),
                parse(o, "reminderLeadHours", defaults.reminderLeadHours()),
                o.getOrDefault("safetyRulesVersion", defaults.safetyRulesVersion()),
                parseBoolean(o, "requireIdentityVerifiedVotes", defaults.requireIdentityVerifiedVotes()),
                parseBoolean(o, "requireIdentityVerifiedInitiatives", defaults.requireIdentityVerifiedInitiatives())
        );
    }

    public Map<String, String> toMap() {
        Map<String, String> m = new ConcurrentHashMap<>();
        m.put("consultationDurationHours", String.valueOf(consultationDurationHours));
        m.put("consultationQuorum", String.valueOf(consultationQuorum));
        m.put("consultationApprovalPercent", String.valueOf(consultationApprovalPercent));
        m.put("initiativeMinLeadHours", String.valueOf(initiativeMinLeadHours));
        m.put("initiativeMaxLeadDays", String.valueOf(initiativeMaxLeadDays));
        m.put("initiativeDefaultMinParticipants", String.valueOf(initiativeDefaultMinParticipants));
        m.put("limitMessagesPerMinute", String.valueOf(limitMessagesPerMinute));
        m.put("limitInitiativesPerWeek", String.valueOf(limitInitiativesPerWeek));
        m.put("limitReportsPerDay", String.valueOf(limitReportsPerDay));
        m.put("reminderLeadHours", String.valueOf(reminderLeadHours));
        m.put("safetyRulesVersion", safetyRulesVersion);
        m.put("requireIdentityVerifiedVotes", String.valueOf(requireIdentityVerifiedVotes));
        m.put("requireIdentityVerifiedInitiatives", String.valueOf(requireIdentityVerifiedInitiatives));
        return m;
    }

    private static long parse(Map<String, String> o, String key, long fallback) {
        try {
            return Long.parseLong(o.getOrDefault(key, String.valueOf(fallback)));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static boolean parseBoolean(Map<String, String> o, String key, boolean fallback) {
        String value = o.getOrDefault(key, String.valueOf(fallback));
        if ("true".equalsIgnoreCase(value.trim())) {
            return true;
        }
        if ("false".equalsIgnoreCase(value.trim())) {
            return false;
        }
        return fallback;
    }
}
