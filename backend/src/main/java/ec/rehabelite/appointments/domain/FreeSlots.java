package ec.rehabelite.appointments.domain;

import ec.rehabelite.staff.ScheduleSlot;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The free starts of a physiotherapist's day (MEJ-07): each slot of its schedule is divided from its start in steps of
 * the appointment duration, and a start is free when the whole appointment fits in the slot, does not overlap a
 * scheduled or attended appointment and has not passed yet.
 */
public final class FreeSlots {

    private FreeSlots() {
    }

    /**
     * @param slots the schedule slots of that day
     * @param busy the scheduled and attended appointments of the physiotherapist on that day
     * @param today today in Quito
     * @param now the time in Quito: on today, a start before it is no longer free
     */
    public static List<AppointmentSlot> of(Long staffId, LocalDate date, List<ScheduleSlot> slots, Duration duration,
            List<AppointmentSlot> busy, LocalDate today, LocalTime now) {
        List<AppointmentSlot> free = new ArrayList<>();
        if (date.isBefore(today)) {
            return free;
        }
        for (ScheduleSlot slot : slots) {
            LocalTime start = slot.start();
            LocalTime end = start.plus(duration);
            while (end.isAfter(start) && !end.isAfter(slot.end())) {
                LocalTime candidateStart = start;
                LocalTime candidateEnd = end;
                boolean passed = date.equals(today) && candidateStart.isBefore(now);
                boolean taken = busy.stream().anyMatch(other ->
                        AppointmentSlot.overlaps(candidateStart, candidateEnd, other.start(), other.end()));
                if (!passed && !taken) {
                    free.add(new AppointmentSlot(staffId, date, candidateStart, candidateEnd));
                }
                start = end;
                end = start.plus(duration);
            }
        }
        return free;
    }

}
