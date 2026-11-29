package pl.edu.pwr.io.controller.community;

import org.springframework.stereotype.Component;
import pl.edu.pwr.io.user.TrustLevel;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.community.UserDirectory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Implementacja portu UserDirectory na bazie modułu users (WNF-42).
 * Zwraca wyłącznie imię i nazwisko (do prezentacji „Imię N.”) oraz flagi
 * niezbędne modułowi – bez e-maili i numerów telefonu (WNF-32).
 */
@Component
public class CommunityUserDirectory implements UserDirectory {

    private final UserRepository users;

    public CommunityUserDirectory(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<UserView> findById(Long userId) {
        return users.findById(userId).map(CommunityUserDirectory::toView);
    }

    @Override
    public Map<Long, UserView> findByIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return users.findAllById(userIds).stream()
                .map(CommunityUserDirectory::toView)
                .collect(Collectors.toMap(UserView::id, Function.identity()));
    }

    /** Faza 2: polityka trust_level (IDENTITY_VERIFIED) – głosowania i inicjatywy. */
    @Override
    public boolean isIdentityVerified(Long userId) {
        return users.findById(userId)
                .map(user -> user.getTrustLevel() == TrustLevel.IDENTITY_VERIFIED)
                .orElse(false);
    }

    private static UserView toView(User user) {
        // Faza 4 (RODO): konto po anonimizacji prezentuje się jako „Użytkownik usunięty”.
        return new UserView(user.getId(), user.getFirstName(), user.getLastName(),
                user.isVerified(), user.isAnonymized());
    }
}
