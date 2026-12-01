package ec.rehabelite.clinicalrecords;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * What the assessment needs to know about the sessions of a treatment (MEJ-08). Declared by clinicalrecords and
 * implemented by sessions, as {@code AuditUserDirectory}: sessions already depends on clinicalrecords, so
 * clinicalrecords never depends on sessions.
 */
public interface TreatmentSessionFacts {

    /** The pain score (EVA) of the most recent completed session of the treatment, or empty without one. */
    Optional<Integer> latestCompletedPainScore(Long treatmentId);

    /** The completed sessions of the treatment (MEJ-10: when an assessment is made, and the reassessment due). */
    long completedSessions(Long treatmentId);

    /**
     * The completed sessions of each treatment, in one statement (MEJ-10: the reassessments due of "Inicio"); a
     * treatment without completed sessions is not a key.
     */
    Map<Long, Long> completedCounts(Collection<Long> treatmentIds);

}
