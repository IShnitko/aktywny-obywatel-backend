package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.community.moderation.ModerationAction;
import pl.edu.pwr.io.community.moderation.ModerationActionRepository;
import pl.edu.pwr.io.community.moderation.ModerationActionRepository;
import pl.edu.pwr.io.community.policy.CategoryPolicy;
import pl.edu.pwr.io.community.policy.CategoryPolicyRepository;
import pl.edu.pwr.io.community.SelfOrganizationLevel;
import pl.edu.pwr.io.community.CommunityParams;
import pl.edu.pwr.io.community.support.CommunityParamsService;

import java.util.List;
import java.util.Map;

/**
 * Administracja modułem (WF-34, WF-41, WF-80, WF-81): polityki kategorii,
 * parametry bez ponownego wdrożenia, decyzje moderatora o kwalifikacji.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CommunityAdminService {

    private final CategoryPolicyRepository policies;
    private final CommunityParamsService params;
    private final ConsultationService consultationService;
    private final ModerationActionRepository actions;

    public List<PolicyDto> listPolicies() {
        return policies.findAll().stream()
                .map(policy -> new PolicyDto(policy.getCategoryCode(),
                        policy.getLevel() == null ? null : policy.getLevel().name(),
                        policy.getUpdatedBy()))
                .toList();
    }

    /** Przypisanie kategorii poziomu samoorganizacji (WF-34). */
    public PolicyDto setPolicy(String categoryCode, SelfOrganizationLevel level, Long adminId) {
        CategoryPolicy policy = policies.findById(categoryCode)
                .orElseGet(() -> new CategoryPolicy(categoryCode, level));
        policy.setLevel(level);
        policy.setUpdatedBy(adminId);
        policies.save(policy);
        actions.save(action(adminId, ModerationAction.ActionType.OVERRIDE_QUALIFICATION,
                "category_policy", null, "Ustawiono poziom " + level + " dla " + categoryCode));
        return new PolicyDto(categoryCode, level.name(), adminId);
    }

    public CommunityParams getParams() {
        return params.get();
    }

    /** Zmiana parametrów modułu bez ponownego wdrożenia (WF-81, WNF-46). */
    public CommunityParams updateParams(Map<String, String> overrides, Long adminId) {
        CommunityParams updated = params.update(overrides);
        actions.save(action(adminId, ModerationAction.ActionType.OVERRIDE_QUALIFICATION,
                "community_config", null, "Zmiana parametrów modułu"));
        return updated;
    }

    /** Akceptacja kwalifikacji przez moderatora (WF-38). */
    public void acceptQualification(Long complaintId, Long moderatorId) {
        consultationService.acceptQualification(complaintId, moderatorId);
        actions.save(action(moderatorId, ModerationAction.ActionType.ACCEPT_QUALIFICATION,
                "complaint", complaintId, "Akceptacja kwalifikacji"));
    }

    /** Ręczna zmiana wyniku kwalifikacji z obowiązkowym uzasadnieniem (WF-41). */
    public void overrideQualification(Long complaintId, boolean approved, String reason, Long moderatorId) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Uzasadnienie jest obowiązkowe");
        }
        consultationService.overrideResult(complaintId, approved, moderatorId, reason);
        actions.save(action(moderatorId, ModerationAction.ActionType.OVERRIDE_QUALIFICATION,
                "complaint", complaintId, reason));
    }

    /** Decyzja o poziomie dla kategorii „Pozostałe zgłoszenia” (WF-38). */
    public void decideLevel(Long complaintId, SelfOrganizationLevel level, Long moderatorId) {
        consultationService.decideLevel(complaintId, level);
        actions.save(action(moderatorId, ModerationAction.ActionType.ACCEPT_QUALIFICATION,
                "complaint", complaintId, "Poziom: " + level));
    }

    private ModerationAction action(Long moderatorId, ModerationAction.ActionType type,
                                    String targetType, Long targetId, String reason) {
        ModerationAction a = new ModerationAction();
        a.setModeratorId(moderatorId);
        a.setAction(type);
        a.setTargetType(targetType);
        a.setTargetId(targetId);
        a.setReason(reason);
        return a;
    }
}
