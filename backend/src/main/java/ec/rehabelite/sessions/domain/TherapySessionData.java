package ec.rehabelite.sessions.domain;

import ec.rehabelite.clinicalrecords.PainZone;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * The fields of a therapy session the physiotherapist writes and may later correct. The sequence number, the
 * responsible and the appointment are not here: the server assigns them and they never change.
 *
 * @param activitiesPerformed optional since MEJ-10 when the session names its interventions; blank is stored as null
 * @param patientInstructions optional; blank is stored as null
 * @param painMap             MEJ-09: the painful zones of the session, empty when nothing hurts, or null when the
 *                            pain map was not recorded (it is optional)
 * @param soap                MEJ-10: the SOAP details (comparison, measurements, tolerance, interventions and home
 *                            exercises); {@link SoapDetails#NONE} for a session without them
 */
public record TherapySessionData(LocalDate sessionDate, LocalTime sessionTime, String sessionType,
        String activitiesPerformed, String clinicalObservations, String patientInstructions, int painScore,
        ProgressStatus progressStatus, SessionStatus status, List<PainZone> painMap, SoapDetails soap) {

    public TherapySessionData {
        soap = soap == null ? SoapDetails.NONE : soap;
    }

    /** A session without SOAP details, as in MEJ-09. */
    public TherapySessionData(LocalDate sessionDate, LocalTime sessionTime, String sessionType,
            String activitiesPerformed, String clinicalObservations, String patientInstructions, int painScore,
            ProgressStatus progressStatus, SessionStatus status, List<PainZone> painMap) {
        this(sessionDate, sessionTime, sessionType, activitiesPerformed, clinicalObservations, patientInstructions,
                painScore, progressStatus, status, painMap, SoapDetails.NONE);
    }

    /** A session without a pain map nor SOAP details, as before MEJ-09. */
    public TherapySessionData(LocalDate sessionDate, LocalTime sessionTime, String sessionType,
            String activitiesPerformed, String clinicalObservations, String patientInstructions, int painScore,
            ProgressStatus progressStatus, SessionStatus status) {
        this(sessionDate, sessionTime, sessionType, activitiesPerformed, clinicalObservations, patientInstructions,
                painScore, progressStatus, status, null, SoapDetails.NONE);
    }

    /** The same data on another day and time (MEJ-10: a session from an appointment takes the appointment's). */
    public TherapySessionData at(LocalDate day, LocalTime time) {
        return new TherapySessionData(day, time, sessionType, activitiesPerformed, clinicalObservations,
                patientInstructions, painScore, progressStatus, status, painMap, soap);
    }

    /**
     * Same data with the optional texts normalized, so "" and null compare as equal, and the zones of the pain map in
     * the order of the catalog.
     */
    TherapySessionData normalized() {
        return new TherapySessionData(sessionDate, sessionTime, sessionType, blankToNull(activitiesPerformed),
                clinicalObservations, blankToNull(patientInstructions), painScore, progressStatus, status,
                painMap == null ? null : PainZone.normalize(painMap), soap);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TherapySessionData[...]";
    }

}
