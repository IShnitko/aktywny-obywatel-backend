package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository repository;

    @Transactional(readOnly = true)
    public List<CategoryDto> getAll() {
        return repository.findAllByOrderBySortOrderAsc().stream()
                .map(this::toDto)
                .toList();
    }

    private CategoryDto toDto(Category c) {
        return new CategoryDto(
                c.getCode(),
                c.getLabel(),
                c.getColor(),
                c.getEmail(),
                c.getTopics(),
                topicEmailsFor(c.getCode()),
                c.getDisclaimer()
        );
    }

    /** Specyficzne mapowania tematów na maile (dla kategorii z rozgałęzieniem). */
    private Map<String, String> topicEmailsFor(String code) {
        return switch (code) {
            case "animals" -> Map.of(
                    "Ranne zwierzęta (Ekostraż)", "info@ekostraz.pl",
                    "Bezdomne zwierzęta (TOZ Wrocław / Schronisko)", "biuro@schroniskowroclaw.pl"
            );
            case "railway" -> Map.of(
                    "PILNE: Zagrożenie życia/zdrowia lub wypadek na przejeździe (Zadzwoń pod 112!)", "112"
            );
            default -> Map.of();
        };
    }
}
