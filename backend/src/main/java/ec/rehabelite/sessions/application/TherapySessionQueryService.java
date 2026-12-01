package ec.rehabelite.sessions.application;

import ec.rehabelite.sessions.PatientSessionView;
import ec.rehabelite.sessions.SessionCount;
import ec.rehabelite.sessions.SessionPainMap;
import ec.rehabelite.sessions.SessionSummary;
import ec.rehabelite.sessions.TherapySessionQueryPort;
import ec.rehabelite.sessions.domain.SessionStatus;
import ec.rehabelite.sessions.domain.TherapySession;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Implements {@link TherapySessionQueryPort} for the other modules. */
@Service
@RequiredArgsConstructor
class TherapySessionQueryService implements TherapySessionQueryPort {

    private final TherapySessionRepository sessionRepository;

    @Override
    @Transactional(readOnly = true)
    public List<SessionSummary> chronological(Long treatmentId) {
        return sessionRepository.findTimeline(treatmentId, null, null).stream()
                .map(TherapySessionQueryService::summaryOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> completedCounts(Collection<Long> treatmentIds) {
        Map<Long, Long> counts = new HashMap<>();
        treatmentIds.forEach(treatmentId -> counts.put(treatmentId, 0L));
        if (!counts.isEmpty()) {
            sessionRepository.countByTreatmentIdsAndStatus(counts.keySet(), SessionStatus.COMPLETED)
                    .forEach(count -> counts.put(count.getTreatmentId(), count.getSessions()));
        }
        return Map.copyOf(counts);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientSessionView> patientView(Long treatmentId) {
        return sessionRepository.findTimeline(treatmentId, null, null).stream()
                .map(TherapySessionQueryService::patientViewOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientSessionView> latestPatientInstruction(Long treatmentId) {
        return sessionRepository.findLatestWithPatientInstructions(treatmentId)
                .map(TherapySessionQueryService::patientViewOf);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionCount> countsByResponsibleAndStatus(Collection<Long> treatmentIds, Long responsibleId,
            LocalDate from, LocalDate to) {
        return sessionRepository.countByResponsibleAndStatus(treatmentIds.toArray(Long[]::new), responsibleId, from, to)
                .stream()
                .map(count -> new SessionCount(count.getResponsibleId(), count.getStatus(), count.getSessions()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionPainMap> painMaps(Long treatmentId) {
        return sessionRepository.findWithPainMap(treatmentId).stream()
                .map(TherapySessionQueryService::painMapOf)
                .toList();
    }

    static SessionPainMap painMapOf(TherapySession session) {
        return new SessionPainMap(session.getId(), session.getSequenceNumber(), session.getSessionDate(),
                session.painMap().orElseThrow());
    }

    /** Only what the patient may read: the clinical observations and the progress status stay in the module. */
    private static PatientSessionView patientViewOf(TherapySession session) {
        return new PatientSessionView(session.getSequenceNumber(), session.getSessionDate(),
                session.getSessionTime(), session.getSessionType(), session.getResponsibleId(),
                session.getPainScore(), session.getActivitiesPerformed(), session.getStatus().name(),
                session.getPatientInstructions());
    }

    private static SessionSummary summaryOf(TherapySession session) {
        return new SessionSummary(session.getId(), session.getTreatmentId(), session.getSequenceNumber(),
                session.getSessionDate(), session.getSessionTime(), session.getStatus().name(),
                session.getStatus() == SessionStatus.COMPLETED, session.getPainScore());
    }

}
