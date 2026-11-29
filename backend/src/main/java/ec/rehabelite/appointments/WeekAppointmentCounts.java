package ec.rehabelite.appointments;

import java.time.LocalDate;
import java.util.Map;

/**
 * The appointments of the clinic week (Monday to Saturday) of each physiotherapist (MEJ-07), for the operations
 * director's board: scheduled, attended and no-show ones, never the cancelled ones.
 *
 * @param byStaff the count of each staff record; a physiotherapist without appointments is not a key
 */
public record WeekAppointmentCounts(LocalDate weekStart, LocalDate weekEnd, Map<Long, Long> byStaff) {

    public long of(Long staffId) {
        return byStaff.getOrDefault(staffId, 0L);
    }

}
