package pl.edu.pwr.io.community;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Port do danych użytkowników. Zdefiniowany w module community, implementowany
 * w warstwie web na podstawie modułu users – dzięki temu community nie zależy
 * od modułu użytkowników (WNF-42).
 */
public interface UserDirectory {

    Optional<UserView> findById(Long userId);

    Map<Long, UserView> findByIds(List<Long> userIds);

    /**
     * Poziom zaufania konta (Faza 2): czy konto jest powiązane z zewnętrzną
     * tożsamością (trust_level = IDENTITY_VERIFIED). Polityka wymogu weryfikacji
     * tożsamości (głosowania / inicjatywy) jest w CommunityParams.
     */
    default boolean isIdentityVerified(Long userId) {
        return false;
    }

    /**
     * Prezentacja autora zgodna z WNF-32/WF-51: „Imię N.”.
     * Dla usuniętego/nieznawanego konta zwracany jest użytkownik anonimowy (WNF-34).
     */
    default String displayName(UserView user) {
        if (user == null || user.deleted()) {
            return "Użytkownik usunięty";
        }
        String first = user.firstName() == null ? "" : user.firstName();
        String initial = user.lastName() == null || user.lastName().isBlank()
                ? ""
                : " " + Character.toUpperCase(user.lastName().charAt(0)) + ".";
        return (first + initial).trim();
    }

    record UserView(Long id, String firstName, String lastName, boolean verified, boolean deleted) {
    }
}
