package ec.rehabelite.appointments.application;

import ec.rehabelite.appointments.AppointmentAttendance;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AttendedAppointment;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link AppointmentAttendance} (MEJ-10, D61): a therapy session registered from an appointment of "Mi agenda" marks
 * it attended. Runs in the transaction of the registration, with the appointment locked.
 */
@Service
@RequiredArgsConstructor
class AppointmentAttendanceService implements AppointmentAttendance {

    static final String NOT_OWN_APPOINTMENT = "Solo el fisioterapeuta de la cita puede registrar su sesión.";
    static final String OTHER_PATIENT = "La cita es de otro paciente: registre la sesión en el tratamiento de ese "
            + "paciente.";
    static final String NOT_ATTENDABLE = "Solo se registra la sesión de una cita agendada o atendida.";
    static final String NOT_STARTED = "La sesión de una cita se registra desde su hora de inicio.";

    private static final Logger log = LoggerFactory.getLogger(AppointmentAttendanceService.class);

    private final AppointmentRepository repository;
    private final PhysiotherapistSchedules schedules;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AttendedAppointment attendForSession(Long appointmentId, Long patientId) {
        Long userId = currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("A session from an appointment needs a user"));
        Appointment appointment = repository.findForUpdate(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(AppointmentService.APPOINTMENT_NOT_FOUND));
        boolean own = schedules.find(appointment.getStaffRecordId())
                .map(PhysiotherapistSchedule::userId)
                .filter(userId::equals)
                .isPresent();
        if (!own) {
            log.info("Session from appointment denied appointmentId={} userId={}", appointmentId, userId);
            throw new ForbiddenOperationException(NOT_OWN_APPOINTMENT);
        }
        if (!appointment.getPatientId().equals(patientId)) {
            throw new BusinessRuleException(OTHER_PATIENT);
        }
        if (appointment.getStatus() == AppointmentStatus.SCHEDULED) {
            if (!appointment.hasStarted(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
                throw new BusinessRuleException(NOT_STARTED);
            }
            appointment.changeStatus(AppointmentStatus.ATTENDED, userId, Instant.now(clock));
            auditLogService.record(AuditAction.STATUS_CHANGE, AppointmentService.ENTITY, appointment.getId());
            log.info("Appointment attended from its session appointmentId={}", appointment.getId());
        } else if (appointment.getStatus() != AppointmentStatus.ATTENDED) {
            throw new BusinessRuleException(NOT_ATTENDABLE);
        }
        return new AttendedAppointment(appointment.getId(), appointment.getAppointmentDate(),
                appointment.getStartTime());
    }

}
