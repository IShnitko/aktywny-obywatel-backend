package pl.edu.pwr.io;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AccountPrivacyService {
    private final UserPrivacyService userPrivacyService;
    private final ComplaintsService complaintsService;

    public void anonymizeByEmail(String email) {
        Long userId = userPrivacyService.anonymizeByEmail(email);
        complaintsService.anonymizeUserData(userId);
    }
}
