package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * An upcoming appointment of a patient, as the portal shows it (MEJ-07): the day, the hours in Quito, the type and the
 * physiotherapist's name. No ids of the patient or of the staff.
 */
public record UpcomingAppointment(LocalDate date, LocalTime start, LocalTime end, AppointmentType type,
        String physiotherapistName) {
}
