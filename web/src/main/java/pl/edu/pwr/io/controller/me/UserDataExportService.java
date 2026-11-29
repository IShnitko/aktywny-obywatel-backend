package pl.edu.pwr.io.controller.me;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.ComplaintRepository;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.gamification.GamificationDtos;
import pl.edu.pwr.io.gamification.PointsService;
import pl.edu.pwr.io.gamification.RewardService;
import pl.edu.pwr.io.user.ConsentService;
import pl.edu.pwr.io.user.User;
import pl.edu.pwr.io.user.UserConsent;
import pl.edu.pwr.io.user.UserRepository;
import pl.edu.pwr.io.community.CommunityQueryService;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Eksport danych osobowych (Faza 4, RODO art. 20 — prawo do przenośności):
 * jeden spójny dokument JSON ze wszystkimi danymi użytkownika rozproszonymi
 * po modułach: profil, zgłoszenia, dyskusje, udział w inicjatywach, głosy
 * w konsultacjach, zgłoszenia nadużyć, księga punktów, wymiany nagród,
 * wersjonowane zgody i akceptacje zasad bezpieczeństwa.
 */
@Service
@RequiredArgsConstructor
public class UserDataExportService {

    private final UserRepository users;
    private final ComplaintsService complaintsService;
    private final CommunityQueryService communityQueries;
    private final PointsService pointsService;
    private final RewardService rewardService;
    private final ConsentService consentService;

    @Transactional(readOnly = true)
    public Map<String, Object> exportFor(Long userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalStateException("Użytkownik nie istnieje: " + userId));

        Map<String, Object> export = new LinkedHashMap<>();
        export.put("generatedAt", LocalDateTime.now().toString());
        export.put("format", "RODO-ART-20-DATA-PORTABILITY");
        export.put("profile", profileSection(user));
        export.put("consents", consentSection(userId));
        export.put("complaints", complaintsSection(userId));
        export.put("community", communityQueries.exportUserData(userId));
        export.put("pointsHistory", pointsService.history(userId));
        export.put("rewardRedemptions", rewardService.redemptionsFor(userId));
        return export;
    }

    private Map<String, Object> profileSection(User user) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", user.getId());
        profile.put("email", user.getEmail());
        profile.put("firstName", user.getFirstName());
        profile.put("lastName", user.getLastName());
        profile.put("verified", user.isVerified());
        profile.put("trustLevel", user.getTrustLevel() == null ? null : user.getTrustLevel().name());
        profile.put("roles", List.of(
                user.isAdmin() ? "ADMIN" : null,
                user.isModerator() ? "MODERATOR" : null).stream().filter(java.util.Objects::nonNull).toList());
        profile.put("anonymized", user.isAnonymized());
        return profile;
    }

    private List<Map<String, Object>> consentSection(Long userId) {
        return consentService.consentsFor(userId).stream()
                .map(c -> {
                    Map<String, Object> entry = new LinkedHashMap<String, Object>();
                    entry.put("type", c.getConsentType());
                    entry.put("documentVersion", c.getDocumentVersion());
                    entry.put("acceptedAt", c.getAcceptedAt());
                    return entry;
                })
                .toList();
    }

    private List<ComplaintResponseDto> complaintsSection(Long userId) {
        return complaintsService.getMyReports(userId, org.springframework.data.domain.Pageable.unpaged())
                .content();
    }
}
