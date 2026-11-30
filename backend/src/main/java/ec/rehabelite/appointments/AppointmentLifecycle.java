package ec.rehabelite.appointments;

import java.util.Collection;

/**
 * Extension point of the appointments' lifecycle (TEC-17): a module that holds something tied to an appointment
 * implements it to react when appointments are cancelled or moved, inside the same transaction. MEJ-12 releases the
 * equipment reservations of a cancelled appointment and validates them again when it is rescheduled.
 * <p>
 * Declared by appointments and implemented by the module that needs it, as {@code ScheduleChangeGuard}: appointments
 * never depends on that module. Every implementation is called; none exists before MEJ-12. A method that throws
 * rolls the change back.
 */
public interface AppointmentLifecycle {

    /** The appointments were cancelled, by the reception or by the system. */
    default void cancelled(Collection<Long> appointmentIds) {
    }

    /** The appointment was moved to another day, time or physiotherapist. */
    default void rescheduled(RescheduledAppointment change) {
    }

}
