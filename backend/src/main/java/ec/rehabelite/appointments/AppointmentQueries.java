package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Public API of the appointments module (MEJ-07), for the patient portal, the operations director's board and, since
 * MEJ-12, the equipment reservations. Never audited: an appointment carries no clinical data.
 */
public interface AppointmentQueries {

    /**
     * The scheduled appointments of the patient that have not ended yet (Quito time), the nearest first. Fixed number
     * of statements: the appointments and the physiotherapists' names.
     */
    List<UpcomingAppointment> upcomingOf(Long patientId);

    /** The appointments of the current clinic week of each physiotherapist, in one statement ({@code GROUP BY}). */
    WeekAppointmentCounts currentWeekCounts();

    /**
     * The appointment, locked in share mode until the caller's transaction ends (MEJ-12): a reservation of equipment
     * waits for a cancellation or a rescheduling of the same appointment running at the same time (they lock it for
     * update), so it never stays active on a cancelled appointment. Requires an open transaction.
     */
    Optional<BookedAppointment> lockForEquipment(Long appointmentId);

    /** The appointments among the ids that were attended (MEJ-12: the usage of the equipment), in one statement. */
    Set<Long> attendedAmong(Collection<Long> appointmentIds);

    /**
     * The scheduled and attended appointments of the days, by day and hour, in one statement (MEJ-12: the synthetic
     * reservations of the {@code dev} seed).
     */
    List<BookedAppointment> busyBetween(LocalDate from, LocalDate to);

}
