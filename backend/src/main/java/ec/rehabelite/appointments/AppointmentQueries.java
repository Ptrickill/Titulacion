package ec.rehabelite.appointments;

import java.util.List;

/**
 * Public API of the appointments module (MEJ-07), for the patient portal and the operations director's board. Read
 * only and never audited: an appointment carries no clinical data.
 */
public interface AppointmentQueries {

    /**
     * The scheduled appointments of the patient that have not ended yet (Quito time), the nearest first. Fixed number
     * of statements: the appointments and the physiotherapists' names.
     */
    List<UpcomingAppointment> upcomingOf(Long patientId);

    /** The appointments of the current clinic week of each physiotherapist, in one statement ({@code GROUP BY}). */
    WeekAppointmentCounts currentWeekCounts();

}
