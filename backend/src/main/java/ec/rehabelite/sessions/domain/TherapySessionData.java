package ec.rehabelite.sessions.domain;

import ec.rehabelite.clinicalrecords.PainZone;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * The fields of a therapy session the physiotherapist writes and may later correct. The sequence number and the
 * responsible are not here: the server assigns them and they never change.
 *
 * @param patientInstructions optional; blank is stored as null
 * @param painMap             MEJ-09: the painful zones of the session, empty when nothing hurts, or null when the
 *                            pain map was not recorded (it is optional)
 */
public record TherapySessionData(LocalDate sessionDate, LocalTime sessionTime, String sessionType,
        String activitiesPerformed, String clinicalObservations, String patientInstructions, int painScore,
        ProgressStatus progressStatus, SessionStatus status, List<PainZone> painMap) {

    /** A session without a pain map, as before MEJ-09. */
    public TherapySessionData(LocalDate sessionDate, LocalTime sessionTime, String sessionType,
            String activitiesPerformed, String clinicalObservations, String patientInstructions, int painScore,
            ProgressStatus progressStatus, SessionStatus status) {
        this(sessionDate, sessionTime, sessionType, activitiesPerformed, clinicalObservations, patientInstructions,
                painScore, progressStatus, status, null);
    }

    /**
     * Same data with the optional text normalized, so "" and null compare as equal, and the zones of the pain map in
     * the order of the catalog.
     */
    TherapySessionData normalized() {
        String instructions = patientInstructions == null || patientInstructions.isBlank() ? null : patientInstructions;
        return new TherapySessionData(sessionDate, sessionTime, sessionType, activitiesPerformed,
                clinicalObservations, instructions, painScore, progressStatus, status,
                painMap == null ? null : PainZone.normalize(painMap));
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TherapySessionData[...]";
    }

}
