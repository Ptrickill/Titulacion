package ec.rehabelite.clinicalrecords;

import java.util.Optional;

/**
 * What the assessment needs to know about the sessions of a treatment (MEJ-08). Declared by clinicalrecords and
 * implemented by sessions, as {@code AuditUserDirectory}: sessions already depends on clinicalrecords, so
 * clinicalrecords never depends on sessions.
 */
public interface TreatmentSessionFacts {

    /** The pain score (EVA) of the most recent completed session of the treatment, or empty without one. */
    Optional<Integer> latestCompletedPainScore(Long treatmentId);

}
