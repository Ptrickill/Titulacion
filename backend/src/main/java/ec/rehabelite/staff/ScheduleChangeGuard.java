package ec.rehabelite.staff;

import java.util.List;

/**
 * Checks a new weekly schedule of a physiotherapist before it is saved (MEJ-07). Declared here and implemented by the
 * appointments module, which knows the appointments, so staff never depends on appointments (like
 * {@code AuditUserDirectory}). It runs inside the replacement, with the staff record locked.
 */
public interface ScheduleChangeGuard {

    /**
     * @param staffId the staff record whose schedule changes
     * @param newSlots the new slots, already checked and merged
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if future appointments would fall outside the new
     *         slots
     */
    void checkScheduleChange(Long staffId, List<ScheduleSlot> newSlots);

}
