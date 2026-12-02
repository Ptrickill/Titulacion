/**
 * Appointments (MEJ-07).
 * <p>
 * The clinic's agenda: the reception books, reschedules and cancels appointments of patients with the physiotherapists
 * inside their weekly schedules; the physiotherapist reads its own agenda ("Mi agenda") and records the attendance;
 * the patient reads its upcoming appointments in the portal. Uses patients, staff, auth, clinicalrecords and audit
 * only through their public interfaces, and implements staff's {@code ScheduleChangeGuard}; portal and assignments use
 * {@link ec.rehabelite.appointments.AppointmentQueries}. Since MEJ-10 sessions registers a therapy session from an
 * appointment ({@link ec.rehabelite.appointments.AppointmentAttendance}) and implements
 * {@link ec.rehabelite.appointments.AppointmentSessionLinks}; appointments never depends on sessions. No clinical free
 * text: the care is in the clinical record.
 * Only types in this root package are the module's public API; web, application and domain are internal.
 */
@ApplicationModule(displayName = "Appointments")
package ec.rehabelite.appointments;

import org.springframework.modulith.ApplicationModule;
