package pl.edu.pwr.io.community;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.edu.pwr.io.common.BusinessException;
import pl.edu.pwr.io.community.consultation.Consultation;
import pl.edu.pwr.io.community.consultation.ConsultationRepository;
import pl.edu.pwr.io.community.consultation.ConsultationResult;
import pl.edu.pwr.io.community.consultation.ConsultationStatus;
import pl.edu.pwr.io.community.consultation.ConsultationVoteRepository;
import pl.edu.pwr.io.community.VoteOption;
import pl.edu.pwr.io.community.initiative.Initiative;
import pl.edu.pwr.io.community.initiative.InitiativeRepository;
import pl.edu.pwr.io.community.initiative.InitiativeState;
import pl.edu.pwr.io.community.initiative.Participation;
import pl.edu.pwr.io.community.ParticipationAnswer;
import pl.edu.pwr.io.community.initiative.ParticipationRepository;
import pl.edu.pwr.io.community.support.SafetyAcceptanceRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Zapytania modułu community: stan kwalifikacji (WF-39), filtry mapy (WF-72),
 * wyszukiwanie inicjatyw w promieniu (WF-73), „Moje inicjatywy” (WF-74),
 * statystyki panelu administratora (WF-82).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CommunityQueryService {

    private static final List<InitiativeState> ACTIVE_STATES = List.of(
            InitiativeState.PROPONOWANA, InitiativeState.ZBIERANIE_UCZESTNIKOW,
            InitiativeState.POTWIERDZONA, InitiativeState.W_TRAKCIE,
            InitiativeState.OCZEKUJE_NA_WERYFIKACJE);

    private final ConsultationRepository consultations;
    private final ConsultationVoteRepository votes;
    private final InitiativeRepository initiatives;
    private final ParticipationRepository participations;
    private final SafetyAcceptanceRepository safetyAcceptances;

    /** Stan kwalifikacji zgłoszenia widoczny także dla gościa (WF-39) – bez listy uczestników. */
    public QualificationStatusDto qualification(Long complaintId) {
        return consultations.findByComplaintId(complaintId)
                .map(consultation -> new QualificationStatusDto(
                        consultation.getCategoryCode(),
                        consultation.getPolicyLevel() == null ? null : consultation.getPolicyLevel().name(),
                        consultation.getStatus().name(),
                        consultation.getResult().name(),
                        consultation.getClosesAt(),
                        consultation.isBlockedByObjection(),
                        consultation.getObjectionReason(),
                        voteCounts(consultation),
                        initiativeSummary(complaintId)))
                .orElseGet(() -> new QualificationStatusDto(
                        null, "BRAK_KONSULTACJI", null, null, null, false, null, new VoteCounts(0, 0, 0), null));
    }

    /** Czy mieszkaniec może utworzyć inicjatywę dla zgłoszenia (WF-52). */
    public boolean canCreateInitiative(Long complaintId) {
        Consultation consultation = consultations.findByComplaintId(complaintId).orElse(null);
        if (consultation == null || consultation.isBlockedByObjection()
                || consultation.getResult() != ConsultationResult.APPROVED) {
            return false;
        }
        return initiatives.findFirstByComplaintIdAndStateIn(complaintId, ACTIVE_STATES).isEmpty();
    }

    /** ID zgłoszeń zakwalifikowanych lub z aktywną inicjatywą – filtry mapy (WF-72). */
    public List<Long> complaintIdsForMapFilter(String filter) {
        if ("initiative".equalsIgnoreCase(filter)) {
            return initiatives.findByStateInAndStartsAtAfter(ACTIVE_STATES, LocalDateTime.now())
                    .stream().map(Initiative::getComplaintId).distinct().toList();
        }
        if ("qualified".equalsIgnoreCase(filter)) {
            return consultations
                    .findByStatus(ConsultationStatus.CLOSED).stream()
                    .filter(c -> c.getResult() == ConsultationResult.APPROVED)
                    .map(Consultation::getComplaintId)
                    .toList();
        }
        // Trwające głosowania mieszkańców (konsultacje OPEN) – dla sekcji inicjatyw na stronie głównej
        if ("voting".equalsIgnoreCase(filter)) {
            return consultations
                    .findByStatus(ConsultationStatus.OPEN).stream()
                    .map(Consultation::getComplaintId)
                    .distinct()
                    .toList();
        }
        throw new BusinessException("Nieznany filtr mapy", HttpStatus.BAD_REQUEST);
    }

    /** Nadchodzące inicjatywy w promieniu od punktu (WF-73) – filtr Haversine w pamięci. */
    public List<InitiativeBrief> upcomingWithinRadius(double lat, double lon, double radiusKm) {
        double latDelta = radiusKm / 111.0;
        double lonDelta = radiusKm / (111.0 * Math.max(Math.cos(Math.toRadians(lat)), 0.01));
        return initiatives.findByStateInAndStartsAtAfter(ACTIVE_STATES, LocalDateTime.now()).stream()
                .filter(i -> i.getLat() != null && i.getLon() != null)
                .filter(i -> Math.abs(i.getLat() - lat) <= latDelta && Math.abs(i.getLon() - lon) <= lonDelta)
                .filter(i -> haversineKm(lat, lon, i.getLat(), i.getLon()) <= radiusKm)
                .map(CommunityQueryService::toBrief)
                .toList();
    }

    /** Mapowanie encji na kompaktową reprezentację API. */
    public static InitiativeBrief toBrief(Initiative i) {
        return new InitiativeBrief(i.getId(), i.getComplaintId(), i.getTitle(), i.getStartsAt(),
                i.getState() == null ? null : i.getState().name(), i.getLat(), i.getLon(),
                i.getMeetingPlace(), i.getMinParticipants(), i.getMaxParticipants());
    }

    /** „Moje inicjatywy”: organizowane i z deklaracją udziału (WF-74). */
    public MyInitiatives myInitiatives(Long userId) {
        List<InitiativeBrief> organized = initiatives.findByOrganizerId(userId).stream()
                .map(CommunityQueryService::toBrief)
                .toList();
        List<Long> ids = participations.findByUserId(userId).stream()
                .map(Participation::getInitiativeId)
                .toList();
        List<InitiativeBrief> joined = ids.isEmpty() ? List.of()
                : initiatives.findAllById(ids).stream().map(CommunityQueryService::toBrief).toList();
        return new MyInitiatives(organized, joined);
    }

    /** Wyniki ankiety udziału (WF-57): liczby per odpowiedź; lista uczestników dla zalogowanych. */
    public ParticipationSummary participationSummary(Long initiativeId, boolean includeParticipants) {
        long yes = participations.countByInitiativeIdAndAnswer(initiativeId, ParticipationAnswer.YES);
        long maybe = participations.countByInitiativeIdAndAnswer(initiativeId, ParticipationAnswer.MAYBE);
        long no = participations.countByInitiativeIdAndAnswer(initiativeId, ParticipationAnswer.NO);
        List<Participation> people = includeParticipants
                ? participations.findByInitiativeId(initiativeId)
                : List.of();
        return new ParticipationSummary(yes, maybe, no,
                includeParticipants ? people.stream()
                        .filter(p -> p.getAnswer() != ParticipationAnswer.NO)
                        .map(p -> new ParticipantEntry(p.getUserId(), p.getAnswer().name(), p.isWaitlisted()))
                        .toList() : List.of());
    }

    /** Statystyki panelu (WF-82). */
    public CommunityStats stats() {
        return new CommunityStats(
                consultations.count(),
                initiatives.count(),
                initiatives.countByStateIn(ACTIVE_STATES),
                participations.count());
    }

    private VoteCounts voteCounts(Consultation consultation) {
        return new VoteCounts(
                votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.POSSIBLE_BY_RESIDENTS),
                votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.NEEDS_INSTITUTION),
                votes.countByConsultationIdAndOption(consultation.getId(), VoteOption.NO_OPINION));
    }

    private InitiativeSummary initiativeSummary(Long complaintId) {
        return initiatives.findFirstByComplaintIdAndStateIn(complaintId, ACTIVE_STATES)
                .map(i -> new InitiativeSummary(i.getId(), i.getTitle(), i.getState().name(),
                        i.getStartsAt(), i.getMinParticipants(), i.getMaxParticipants()))
                .orElse(null);
    }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * 6371.0 * Math.asin(Math.sqrt(a));
    }

    public record VoteCounts(long possible, long needsInstitution, long noOpinion) {}

    public record InitiativeSummary(Long id, String title, String state,
                                    LocalDateTime startsAt, int minParticipants, Integer maxParticipants) {}

    public record QualificationStatusDto(String categoryCode, String level, String consultationStatus,
                                         String result, LocalDateTime closesAt, boolean blockedByObjection,
                                         String objectionReason, VoteCounts votes, InitiativeSummary initiative) {}

    public record ParticipantEntry(Long userId, String answer, boolean waitlisted) {}

    public record ParticipationSummary(long yes, long maybe, long no, List<ParticipantEntry> participants) {}

    public record MyInitiatives(List<InitiativeBrief> organized, List<InitiativeBrief> participated) {}

    public record CommunityStats(long consultations, long initiatives, long activeInitiatives,
                                 long participations) {}
}
