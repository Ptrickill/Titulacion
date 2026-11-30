package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * An appointment moved by the reception (TEC-17): its staff record, day and hours before and after the change, in local
 * time of Quito.
 */
public record RescheduledAppointment(
        Long appointmentId,
        Long previousStaffId,
        LocalDate previousDate,
        LocalTime previousStart,
        LocalTime previousEnd,
        Long staffId,
        LocalDate date,
        LocalTime start,
        LocalTime end) {

    /** Whether the appointment changed of physiotherapist. */
    public boolean changedStaff() {
        return !previousStaffId.equals(staffId);
    }

}
