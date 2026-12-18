package ec.rehabelite.sessions.domain;

/** The therapy session registered from an appointment (MEJ-10): only the two ids. */
public interface AppointmentSession {

    Long getAppointmentId();

    Long getSessionId();

}
