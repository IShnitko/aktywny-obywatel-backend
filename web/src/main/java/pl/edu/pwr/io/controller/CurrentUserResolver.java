package pl.edu.pwr.io.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserRepository;

/**
 * Rozpoznawanie bieżącego użytkownika z kontekstu bezpieczeństwa (JWT, WNF-26).
 * Endpointy /api/complaints/** są publiczne dla podglądu, więc operacje zapisu
 * dodatkowo wymagają uwierzytelnienia (WNF-30).
 */
@Component
public class CurrentUserResolver {

    private final UserRepository users;

    public CurrentUserResolver(UserRepository users) {
        this.users = users;
    }

    /** Identyfikator zalogowanego mieszkańca albo null dla gościa. */
    public Long currentUserIdOrNull() {
        String email = principalEmail();
        if (email == null) {
            return null;
        }
        return users.findByEmail(email).map(User::getId).orElse(null);
    }

    public Long requireUserId() {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            throw new BusinessException("Operacja wymaga zalogowania", HttpStatus.UNAUTHORIZED);
        }
        return userId;
    }

    public boolean isModeratorOrAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream().anyMatch(a ->
                a.getAuthority().equals("ROLE_MODERATOR") || a.getAuthority().equals("ROLE_ADMIN"));
    }

    private String principalEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserDetails details)) {
            return null;
        }
        return details.getUsername();
    }
}
