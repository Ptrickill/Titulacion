package ec.rehabelite.sessions.application;

import ec.rehabelite.clinicalrecords.TreatmentSessionFacts;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link TreatmentSessionFacts} (MEJ-08): what the assessment of clinicalrecords needs to know about the sessions. */
@Service
@RequiredArgsConstructor
class TreatmentSessionFactsService implements TreatmentSessionFacts {

    private final TherapySessionRepository sessionRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<Integer> latestCompletedPainScore(Long treatmentId) {
        return sessionRepository.findLatestCompletedPainScore(treatmentId).map(Short::intValue);
    }

}
