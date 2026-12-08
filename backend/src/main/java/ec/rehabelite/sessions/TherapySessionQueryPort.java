package ec.rehabelite.sessions;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Public API of the sessions module: how other modules (the patient portal, ...) read therapy sessions. They never
 * use the module's web, application or domain packages. Reads through this port are not audited here: the caller
 * audits its own operation.
 */
public interface TherapySessionQueryPort {

    /**
     * The sessions of the treatment in chronological order (date, time and sequence number), whatever their status.
     * One statement, whatever the number of sessions.
     */
    List<SessionSummary> chronological(Long treatmentId);

    /**
     * The number of sessions that took place (COMPLETED) in each of the treatments, in one statement. Every id of
     * the collection is a key of the result; a treatment without completed sessions maps to 0.
     */
    Map<Long, Long> completedCounts(Collection<Long> treatmentIds);

    /**
     * The sessions of the treatment as its patient may read them (HU-13), in chronological order (date, time and
     * sequence number) and whatever their status. One statement, whatever the number of sessions.
     */
    List<PatientSessionView> patientView(Long treatmentId);

    /**
     * The most recent session (by date, time and sequence number) that has instructions for the patient, whatever
     * its status; empty when no session of the treatment has any. One statement that reads a single row.
     */
    Optional<PatientSessionView> latestPatientInstruction(Long treatmentId);

    /**
     * The sessions of the treatments, counted per physiotherapist who registered them and per status (HU-14). With a
     * {@code responsibleId}, only the sessions that physiotherapist registered, whoever the current responsible of
     * the treatment is. With {@code from} or {@code to} (HU-15), only the sessions dated between them, both included
     * (dates in Quito); null does not bound. A physiotherapist without sessions with a status has no row. One
     * statement, whatever the number of treatments, even with none.
     */
    List<SessionCount> countsByResponsibleAndStatus(Collection<Long> treatmentIds, Long responsibleId,
            LocalDate from, LocalDate to);

    /**
     * The pain maps recorded in the sessions of the treatment (MEJ-09), in chronological order (date, time and sequence
     * number). A session without a recorded map is not in the list. One statement, whatever the number of sessions.
     */
    List<SessionPainMap> painMaps(Long treatmentId);

    /**
     * The sessions of the treatment as coded data only (HU-16: the input of an AI summary), in chronological order
     * (date, time and sequence number) and whatever their status: never a free text. A fixed number of statements
     * (the sessions and one per SOAP collection), whatever the number of sessions.
     */
    List<CodedSessionView> codedView(Long treatmentId);

}
