package pl.edu.pwr.io.community.support;

import lombok.RequiredArgsConstructor;
import pl.edu.pwr.io.community.CommunityParams;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

/**
 * Parametry modułu z nadpisaniami z bazy (WF-81, WNF-46): administrator
 * zmienia je w panelu bez ponownego wdrożenia.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CommunityParamsService {

    private final ConfigEntryRepository config;

    public CommunityParams get() {
        Map<String, String> values = new HashMap<>();
        config.findAll().forEach(entry -> values.put(entry.getKey(), entry.getValue()));
        return CommunityParams.fromMap(values);
    }

    /** Aktualizacja parametrów z walidacją zakresów. */
    public CommunityParams update(Map<String, String> overrides) {
        Map<String, String> newValues = get().toMap();
        newValues.putAll(overrides);
        CommunityParams candidate = CommunityParams.fromMap(newValues);
        validate(candidate);
        for (Map.Entry<String, String> e : newValues.entrySet()) {
            config.findById(e.getKey())
                    .ifPresentOrElse(
                            entry -> entry.setValue(e.getValue()),
                            () -> config.save(new ConfigEntry(e.getKey(), e.getValue())));
        }
        return candidate;
    }

    private void validate(CommunityParams candidate) {
        if (candidate.consultationDurationHours() < 1 || candidate.consultationDurationHours() > 7 * 24) {
            throw new IllegalArgumentException("Czas konsultacji musi mieścić się w zakresie 1–168 godzin");
        }
        if (candidate.consultationQuorum() < 1 || candidate.consultationQuorum() > 1000) {
            throw new IllegalArgumentException("Kworum musi mieścić się w zakresie 1–1000");
        }
        if (candidate.consultationApprovalPercent() < 50 || candidate.consultationApprovalPercent() > 100) {
            throw new IllegalArgumentException("Próg poparcia musi mieścić się w zakresie 50–100%");
        }
        if (candidate.initiativeMinLeadHours() < 1 || candidate.initiativeMinLeadHours() > 24 * 30) {
            throw new IllegalArgumentException("Minimalne wyprzedzenie inicjatywy jest nieprawidłowe");
        }
        if (candidate.safetyRulesVersion() == null || candidate.safetyRulesVersion().isBlank()) {
            throw new IllegalArgumentException("Wersja zasad bezpieczeństwa jest wymagana");
        }
    }
}
