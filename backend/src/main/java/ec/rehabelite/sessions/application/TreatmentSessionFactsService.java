package ec.rehabelite.sessions.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.clinicalrecords.TreatmentSessionFacts;
import ec.rehabelite.sessions.domain.SessionStatus;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import ec.rehabelite.sessions.domain.TreatmentSessionCount;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link TreatmentSessionFacts} (MEJ-08): what the assessment of clinicalrecords needs to know about the sessions; since
 * MEJ-10, the completed sessions to know when a reassessment is due.
 */
@Service
@RequiredArgsConstructor
class TreatmentSessionFactsService implements TreatmentSessionFacts {

    private final TherapySessionRepository sessionRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<Integer> latestCompletedPainScore(Long treatmentId) {
        return sessionRepository.findLatestCompletedPainScore(treatmentId).map(Short::intValue);
    }

    @Override
    @Transactional(readOnly = true)
    public long completedSessions(Long treatmentId) {
        return sessionRepository.countByTreatmentIdAndStatus(treatmentId, SessionStatus.COMPLETED);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> completedCounts(Collection<Long> treatmentIds) {
        if (treatmentIds.isEmpty()) {
            return Map.of();
        }
        return sessionRepository.countByTreatmentIdsAndStatus(treatmentIds, SessionStatus.COMPLETED).stream()
                .collect(toMap(TreatmentSessionCount::getTreatmentId, TreatmentSessionCount::getSessions));
    }

}
