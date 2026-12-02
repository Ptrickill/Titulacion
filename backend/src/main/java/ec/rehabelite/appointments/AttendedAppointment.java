package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.time.LocalTime;

/** The appointment a therapy session was registered from (MEJ-10): its id, day and start time in Quito. */
public record AttendedAppointment(Long id, LocalDate date, LocalTime start) {
}
