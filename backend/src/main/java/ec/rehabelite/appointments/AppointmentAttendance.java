package ec.rehabelite.appointments;

/**
 * Registering a therapy session from an appointment of "Mi agenda" (MEJ-10, D61). The sessions module calls it inside
 * the transaction of the registration: the appointment stays locked until it ends, so the same appointment never gets
 * two sessions (the unique appointment of a session is the backup).
 */
public interface AppointmentAttendance {

    /**
     * Checks that the authenticated physiotherapist may register the session of the appointment and marks it
     * attended. A scheduled appointment that already started becomes ATTENDED (audited as STATUS_CHANGE Appointment);
     * an appointment already ATTENDED stays as it is. The caller checks that it has no session yet.
     *
     * @param patientId the patient of the treatment of the session
     * @return the day and the time of the appointment, which become the session's
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the appointment does not exist
     * @throws ec.rehabelite.shared.domain.ForbiddenOperationException if it is another physiotherapist's (403,
     *         audited as ACCESS_DENIED)
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if it is another patient's, has not started yet, or
     *         was cancelled or marked as a no-show
     */
    AttendedAppointment attendForSession(Long appointmentId, Long patientId);

}
