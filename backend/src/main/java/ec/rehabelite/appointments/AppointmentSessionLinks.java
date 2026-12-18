package ec.rehabelite.appointments;

import java.util.Collection;
import java.util.Map;

/**
 * Which appointments already have their therapy session (MEJ-10, D62): "Mi agenda" offers "Registrar sesión" only
 * while an appointment has none, and "Ver sesión" after. Declared by appointments and implemented by sessions, as
 * {@code ScheduleChangeGuard}: sessions already depends on appointments, so appointments never depends on sessions.
 */
public interface AppointmentSessionLinks {

    /**
     * The session registered from each of the appointments that has one, in one statement; none for an empty
     * collection. Only the ids: no clinical content.
     */
    Map<Long, Long> sessionsOf(Collection<Long> appointmentIds);

}
