package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * An appointment as the equipment module sees it (MEJ-12): its patient, the physiotherapist's staff record, its day
 * and hours (local time of Quito) and its status. No names and no clinical data.
 */
public record BookedAppointment(Long id, Long patientId, Long staffRecordId, LocalDate date, LocalTime start,
        LocalTime end, AppointmentStatus status) {

    /** Whether it has ended at that moment of the clinic's day. */
    public boolean hasEnded(LocalDate today, LocalTime now) {
        return date.isBefore(today) || date.equals(today) && !end.isAfter(now);
    }

}
