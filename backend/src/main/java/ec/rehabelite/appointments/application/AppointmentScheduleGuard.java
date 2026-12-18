package ec.rehabelite.appointments.application;

import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.staff.ScheduleChangeGuard;
import ec.rehabelite.staff.ScheduleSlot;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link ScheduleChangeGuard} (MEJ-07): a new weekly schedule cannot leave scheduled appointments that have not ended
 * outside its slots; they must be rescheduled first. Runs in the replacement's transaction, with the staff record
 * locked, so no booking can slip in between.
 */
@Component
@RequiredArgsConstructor
class AppointmentScheduleGuard implements ScheduleChangeGuard {

    private final AppointmentRepository repository;
    private final Clock clock;

    @Override
    public void checkScheduleChange(Long staffId, List<ScheduleSlot> newSlots) {
        long outside = repository.findUpcomingOfStaff(staffId, ClinicCalendar.today(clock),
                        ClinicCalendar.timeNow(clock))
                .stream()
                .filter(appointment -> newSlots.stream().noneMatch(slot -> covers(slot, appointment)))
                .count();
        if (outside == 1) {
            throw new BusinessRuleException(
                    "Hay 1 cita agendada fuera del nuevo horario. Reprográmela antes de cambiarlo.");
        }
        if (outside > 1) {
            throw new BusinessRuleException("Hay %d citas agendadas fuera del nuevo horario. Reprográmelas antes de "
                    .formatted(outside) + "cambiarlo.");
        }
    }

    private static boolean covers(ScheduleSlot slot, Appointment appointment) {
        return slot.covers(appointment.getAppointmentDate().getDayOfWeek(), appointment.getStartTime(),
                appointment.getEndTime());
    }

}
