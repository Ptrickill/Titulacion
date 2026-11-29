package ec.rehabelite.appointments.domain;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Where and when an appointment takes place (MEJ-07): the physiotherapist's staff record, the day and the half-open
 * range [start, end) in local time of Quito.
 */
public record AppointmentSlot(Long staffId, LocalDate date, LocalTime start, LocalTime end) {

    /** Whether both ranges share a moment; back-to-back appointments do not overlap. */
    public static boolean overlaps(LocalTime start, LocalTime end, LocalTime otherStart, LocalTime otherEnd) {
        return start.isBefore(otherEnd) && otherStart.isBefore(end);
    }

}
