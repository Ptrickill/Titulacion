package ec.rehabelite.appointments.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.appointments.AppointmentQueries;
import ec.rehabelite.appointments.UpcomingAppointment;
import ec.rehabelite.appointments.WeekAppointmentCounts;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.appointments.domain.AppointmentRepository.StaffCount;
import ec.rehabelite.appointments.domain.ClinicWeek;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AppointmentQueries} (MEJ-07): the portal's upcoming appointments and the board's counts. */
@Service
@RequiredArgsConstructor
class AppointmentQueryService implements AppointmentQueries {

    private final AppointmentRepository repository;
    private final PhysiotherapistSchedules schedules;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<UpcomingAppointment> upcomingOf(Long patientId) {
        List<Appointment> appointments = repository.findUpcomingOfPatient(patientId, ClinicCalendar.today(clock),
                ClinicCalendar.timeNow(clock));
        if (appointments.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = schedules.all().stream()
                .collect(toMap(PhysiotherapistSchedule::staffId, PhysiotherapistSchedule::fullName));
        return appointments.stream()
                .map(appointment -> new UpcomingAppointment(appointment.getAppointmentDate(),
                        appointment.getStartTime(), appointment.getEndTime(), appointment.getType(),
                        names.get(appointment.getStaffRecordId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public WeekAppointmentCounts currentWeekCounts() {
        ClinicWeek week = ClinicWeek.of(ClinicCalendar.today(clock));
        Map<Long, Long> counts = repository.countByStaffBetween(week.start(), week.end(), AppointmentService.VISIBLE)
                .stream()
                .collect(toMap(StaffCount::getStaffId, StaffCount::getTotal));
        return new WeekAppointmentCounts(week.start(), week.end(), counts);
    }

}
