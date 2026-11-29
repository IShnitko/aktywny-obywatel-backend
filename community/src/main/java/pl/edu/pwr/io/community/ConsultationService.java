package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.consultation.ConsultationStatus;
import pl.edu.pwr.io.community.consultation.ConsultationTally;
import pl.edu.pwr.io.community.consultation.ConsultationVote;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;
import pl.edu.pwr.io.community.VoteOption;
import pl.edu.pwr.io.community.message.DiscussionMessage;
import pl.edu.pwr.io.community.message.DiscussionMessageRepository;
import pl.edu.pwr.io.community.message.MessageType;
import pl.edu.pwr.io.community.policy.CategoryPolicy;
import pl.edu.pwr.io.community.policy.CategoryPolicyRepository;
import pl.edu.pwr.io.community.SelfOrganizationLevel;
import pl.edu.pwr.io.community.support.CommunityParamsService;
import pl.edu.pwr.io.events.ComplaintCreatedEvent;
import pl.edu.pwr.io.events.ConsultationCompletedEvent;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Kwalifikacja problemu: start konsultacji po utworzeniu zgłoszenia (WF-35),
 * głosowanie (WF-36), zamykanie i wyznaczanie wyniku (WF-37), akceptacje
 * moderatora (WF-38, WF-41), sprzeciw instytucji (WF-40).
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ConsultationService {

    private final ConsultationRepository consultations;
    private final ConsultationVoteRepository votes;
    private final CategoryPolicyRepository policies;
    private final CommunityParamsService params;
    private final DiscussionMessageRepository messages;
    private final ApplicationEventPublisher events;
    private final UserDirectory userDirectory;

    /** Start konsultacji po utworzeniu zgłoszenia (WF-35); wywoływane z koordynatora zdarzeń. */
    public void startForComplaint(ComplaintCreatedEvent event) {
        startForComplaint(event, false);
    }

    /**
     * Ręczne uruchomienie konsultacji przez mieszkańca (np. dla kategorii wykluczonych
     * polityką WF-35). Idempotentne — istniejąca konsultacja pozostaje bez zmian.
     */
    public void startForComplaintForced(ComplaintCreatedEvent event) {
        startForComplaint(event, true);
    }

    private void startForComplaint(ComplaintCreatedEvent event, boolean force) {
        SelfOrganizationLevel level = policies.findById(event.category())
                .map(CategoryPolicy::getLevel)
                .orElse(SelfOrganizationLevel.EXCLUDED);

        if (level == SelfOrganizationLevel.EXCLUDED && !force) {
            log.info("Konsultacja niedostępna dla zgłoszenia #{} (kategoria {} wykluczona)",
                    event.complaintId(), event.category());
            return;
        }
        if (force && level == SelfOrganizationLevel.EXCLUDED) {
            // Ręcznie uruchomione głosowanie traktujemy jak warunkowe
            level = SelfOrganizationLevel.CONDITIONAL;
        }

        if (consultations.findByComplaintId(event.complaintId()).isPresent()) {
            return; // idempotencja: konsultacja już istnieje
        }

        Consultation consultation = new Consultation();
        consultation.setComplaintId(event.complaintId());
        consultation.setComplaintAuthorId(event.authorId());
        consultation.setCategoryCode(event.category());
        consultation.setPolicyLevel(level);

        if (level == SelfOrganizationLevel.MODERATOR_DECISION) {
            // WF-38: moderator decyduje o poziomie samoorganizacji dla „Pozostałych zgłoszeń”
            consultation.setStatus(ConsultationStatus.WAITING_POLICY);
        } else {
            consultation.setStatus(ConsultationStatus.OPEN);
        }
        consultation.setResult(ConsultationResult.PENDING);
        if (consultation.getStatus() == ConsultationStatus.OPEN) {
            consultation.setClosesAt(LocalDateTime.now().plusHours(params.get().consultationDurationHours()));
        }
        consultations.save(consultation);

        systemMessage(event.complaintId(),
                "Rozpoczęła się konsultacja mieszkańców: czy ten problem można rozwiązać samodzielnie?");
    }

    /** Głos mieszkańca; jeden głos na osobę, zmienialny do zamknięcia (WF-36, WNF-21). */
    public void vote(Long complaintId, Long userId, VoteOption option) {
        Consultation consultation = consultations.findByComplaintId(complaintId)
                .orElseThrow(() -> BusinessException.notFound("Brak konsultacji dla zgłoszenia"));
        if (consultation.getStatus() != ConsultationStatus.OPEN) {
            throw new BusinessException("Konsultacja nie przyjmuje już głosów",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        if (consultation.isBlockedByObjection()) {
            throw new BusinessException(
                    "Samoorganizacja dla tego zgłoszenia została zablokowana po sprzeciwie instytucji",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        // Faza 2: polityka wymagania potwierdzonej tożsamości (community_config)
        if (params.get().requireIdentityVerifiedVotes() && !userDirectory.isIdentityVerified(userId)) {
            throw new BusinessException(
                    "Głosowanie wymaga potwierdzonej tożsamości (IDENTITY_VERIFIED)",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        }

        ConsultationVote existing = votes.findByConsultationIdAndUserId(consultation.getId(), userId).orElse(null);
        if (existing != null) {
            existing.setOption(option); // zmiana głosu do chwili zamknięcia
            votes.save(existing);
        } else {
            votes.save(new ConsultationVote(consultation.getId(), userId, option));
        }
    }

    /** Zamknięcie konsultacji i wyznaczenie wyniku (WF-37); wywoływane też przez zadanie okresowe. */
    public void closeConsultation(Consultation consultation) {
        if (consultation.getStatus() != ConsultationStatus.OPEN) {
            return;
        }
        List<ConsultationVote> all = votes.findByConsultationId(consultation.getId());
        ConsultationResult result = ConsultationTally.evaluate(all, consultation.getPolicyLevel(), params.get());

        long possible = all.stream().filter(v -> v.getOption() == VoteOption.POSSIBLE_BY_RESIDENTS).count();
        long needs = all.stream().filter(v -> v.getOption() == VoteOption.NEEDS_INSTITUTION).count();
        long noOpinion = all.stream().filter(v -> v.getOption() == VoteOption.NO_OPINION).count();

        consultation.setStatus(ConsultationStatus.CLOSED);
        consultation.setResult(result);
        consultation.setClosedAt(LocalDateTime.now());
        consultations.save(consultation);

        events.publishEvent(new ConsultationCompletedEvent(
                consultation.getComplaintId(),
                consultation.getComplaintAuthorId(),
                result == ConsultationResult.APPROVED || result == ConsultationResult.AWAITING_MODERATOR,
                result == ConsultationResult.AWAITING_MODERATOR,
                (int) possible, (int) needs, (int) noOpinion));

        String verdict = switch (result) {
            case APPROVED -> "Mieszkańcy uznali, że problem można rozwiązać samodzielnie. Można utworzyć inicjatywę.";
            case AWAITING_MODERATOR -> "Wynik konsultacji jest pozytywny – oczekuje na akceptację moderatora.";
            case REJECTED -> "Konsultacja zakończona bez poparcia: problem pozostaje do rozwiązania przez instytucję.";
            default -> "Konsultacja zakończona.";
        };
        systemMessage(consultation.getComplaintId(), verdict);
    }

    /** Zamknięcie wszystkich konsultacji, których czas upłynął (WF-37, zadanie okresowe). */
    public void closeExpired() {
        List<Consultation> expired = consultations.findByStatusAndClosesAtBefore(
                ConsultationStatus.OPEN, LocalDateTime.now());
        for (Consultation consultation : expired) {
            closeConsultation(consultation);
        }
    }

    /** Anulowanie konsultacji, gdy zgłoszenie otrzyma status RESOLVED (WF-37, WF-62). */
    public void cancelForComplaint(Long complaintId) {
        consultations.findByComplaintId(complaintId).ifPresent(consultation -> {
            if (consultation.getStatus() == ConsultationStatus.OPEN
                    || consultation.getStatus() == ConsultationStatus.WAITING_POLICY) {
                consultation.setStatus(ConsultationStatus.CANCELLED);
                consultation.setResult(ConsultationResult.CANCELLED);
                consultation.setClosedAt(LocalDateTime.now());
                consultations.save(consultation);
            }
        });
    }

    /** Sprzeciw instytucji: blokuje samoorganizację zgłoszenia (WF-40). */
    public void blockByObjection(Long complaintId, String reason) {
        consultations.findByComplaintId(complaintId).ifPresent(consultation -> {
            consultation.setBlockedByObjection(true);
            consultation.setObjectionReason(reason);
            if (consultation.getStatus() == ConsultationStatus.OPEN
                    || consultation.getStatus() == ConsultationStatus.WAITING_POLICY) {
                consultation.setStatus(ConsultationStatus.CANCELLED);
                consultation.setResult(ConsultationResult.CANCELLED);
                consultation.setClosedAt(LocalDateTime.now());
            }
            consultations.save(consultation);
        });
    }

    /** Akceptacja moderatora dla kategorii warunkowych (WF-38, WF-41). */
    public void acceptQualification(Long complaintId, Long moderatorId) {
        Consultation consultation = consultations.findByComplaintId(complaintId)
                .orElseThrow(() -> BusinessException.notFound("Brak konsultacji dla zgłoszenia"));
        if (consultation.getResult() != ConsultationResult.AWAITING_MODERATOR) {
            throw new BusinessException("Wynik nie oczekuje na akceptację moderatora",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        consultation.setResult(ConsultationResult.APPROVED);
        consultations.save(consultation);
        systemMessage(complaintId, "Moderator zaakceptował samoorganizację dla tego zgłoszenia.");
    }

    /** Ręczna zmiana wyniku kwalifikacji przez moderatora z obowiązkowym uzasadnieniem (WF-41). */
    public void overrideResult(Long complaintId, boolean approved, Long moderatorId, String reason) {
        Consultation consultation = consultations.findByComplaintId(complaintId)
                .orElseThrow(() -> BusinessException.notFound("Brak konsultacji dla zgłoszenia"));
        if (consultation.getStatus() == ConsultationStatus.CANCELLED) {
            throw new BusinessException("Konsultacja anulowana – nie można zmienić wyniku",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        consultation.setStatus(ConsultationStatus.CLOSED);
        consultation.setClosedAt(LocalDateTime.now());
        consultation.setResult(approved ? ConsultationResult.APPROVED : ConsultationResult.REJECTED);
        consultations.save(consultation);
        systemMessage(complaintId, "Moderator zmienił wynik kwalifikacji tego zgłoszenia.");
    }

    /** Ustawienie poziomu przez moderatora dla kategorii „Pozostałe zgłoszenia” (WF-38). */
    public void decideLevel(Long complaintId, SelfOrganizationLevel level) {
        Consultation consultation = consultations.findByComplaintId(complaintId)
                .orElseThrow(() -> BusinessException.notFound("Brak konsultacji dla zgłoszenia"));
        if (consultation.getStatus() != ConsultationStatus.WAITING_POLICY) {
            throw new BusinessException("Poziom tego zgłoszenia nie oczekuje na decyzję",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        consultation.setPolicyLevel(level);
        if (level == SelfOrganizationLevel.EXCLUDED) {
            consultation.setStatus(ConsultationStatus.CANCELLED);
            consultation.setResult(ConsultationResult.CANCELLED);
            consultation.setClosedAt(LocalDateTime.now());
        } else {
            consultation.setStatus(ConsultationStatus.OPEN);
            consultation.setClosesAt(LocalDateTime.now().plusHours(params.get().consultationDurationHours()));
        }
        consultations.save(consultation);
    }

    /** Wiadomość systemowa o zdarzeniach w dyskusji zgłoszenia (WF-50). */
    public void systemMessage(Long complaintId, String content) {
        DiscussionMessage message = new DiscussionMessage();
        message.setComplaintId(complaintId);
        message.setAuthorId(null);
        message.setType(MessageType.SYSTEM);
        message.setContent(content);
        messages.save(message);
    }
}
