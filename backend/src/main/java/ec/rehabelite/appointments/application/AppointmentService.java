package ec.rehabelite.appointments.application;

import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import ec.rehabelite.appointments.AppointmentLifecycle;
import ec.rehabelite.appointments.AppointmentSessionLinks;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.RescheduledAppointment;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.appointments.domain.AppointmentSlot;
import ec.rehabelite.appointments.domain.ClinicWeek;
import ec.rehabelite.appointments.domain.FreeSlots;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUser;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.auth.StaffMember;
import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The clinic's agenda (MEJ-07). The reception books, reschedules and cancels appointments; the appointment's
 * physiotherapist records the attendance. Every booking and rescheduling checks the same rules: the patient may
 * receive care (valid consent and not blocked), the physiotherapist is active, the appointment is not in the past
 * (Quito), fits in one slot of the physiotherapist's schedule and overlaps no scheduled or attended appointment of the
 * physiotherapist or of the patient. The physiotherapist's staff record stays locked while booking, so two bookings
 * of the same slot run one after the other; the {@code EXCLUDE} constraints of V12 are the backstop. Changes are
 * audited; reads are not, because an appointment carries no clinical data.
 */
@Service
@RequiredArgsConstructor
public class AppointmentService {

    static final String ENTITY = "Appointment";
    static final String APPOINTMENT_NOT_FOUND = "La cita no existe.";
    static final String STAFF_NOT_FOUND = "El fisioterapeuta no existe.";
    static final String STAFF_INACTIVE = "El fisioterapeuta no está activo. Elija otro.";
    static final String NO_STAFF_RECORD = "Su cuenta no tiene un registro del personal.";
    static final String IN_THE_PAST = "No se puede agendar una cita en una fecha u hora que ya pasó.";
    static final String OUTSIDE_SCHEDULE = "La cita debe quedar dentro de una franja del horario del fisioterapeuta.";
    static final String SLOT_TAKEN = "Ese espacio acaba de ser tomado. Elija otro.";
    static final String PATIENT_BUSY = "El paciente ya tiene otra cita que se cruza con ese horario.";
    static final String RESCHEDULE_NOT_ALLOWED = "Solo se puede reprogramar una cita agendada que aún no empieza.";
    static final String CANCEL_NOT_ALLOWED = "Solo se puede cancelar una cita agendada.";
    static final String ATTENDANCE_NOT_ALLOWED = "La asistencia solo se registra en una cita agendada.";
    static final String ATTENDANCE_TOO_EARLY = "La asistencia se registra desde la hora de inicio de la cita.";
    static final String TRANSITION_NOT_ALLOWED = "Transición de estado no permitida.";
    static final String ONLY_RECEPTION_CANCELS = "Solo la recepción puede cancelar una cita.";
    static final String ONLY_PHYSIOTHERAPIST_ATTENDS = "La asistencia la registra el fisioterapeuta de la cita.";
    static final String NOT_OWN_APPOINTMENT = "Solo el fisioterapeuta de la cita puede registrar su asistencia.";

    /** The statuses the agendas show; cancelled appointments free their time and are not shown. */
    static final List<AppointmentStatus> VISIBLE = List.of(AppointmentStatus.SCHEDULED, AppointmentStatus.ATTENDED,
            AppointmentStatus.NO_SHOW);

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);
    private static final long NONE = 0L;

    private final AppointmentRepository repository;
    private final PhysiotherapistSchedules schedules;
    private final StaffDirectory staffDirectory;
    private final PatientDirectory patientDirectory;
    private final PatientConsents patientConsents;
    private final ClinicalRecordLookup clinicalRecordLookup;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ObjectProvider<AppointmentLifecycle> lifecycle;
    private final ObjectProvider<AppointmentSessionLinks> sessionLinks;
    private final AppProperties properties;
    private final Clock clock;

    /** What a booking or a rescheduling asks for; a rescheduling ignores the patient. */
    public record AppointmentCommand(Long patientId, Long staffId, LocalDate date, LocalTime start,
            AppointmentType type) {
    }

    /** An appointment with the names the agenda shows. */
    public record AppointmentView(Appointment appointment, String patientName, String physiotherapistName) {
    }

    /**
     * The reception's week: the active physiotherapists shown (all, or the one chosen) with their schedules, the
     * appointments of the week, the free slots of the shown physiotherapists and, when asked for, the appointments
     * the system cancelled that week (TEC-17; empty otherwise).
     */
    public record Agenda(ClinicWeek week, LocalDate today, Duration duration,
            List<PhysiotherapistSchedule> physiotherapists, List<AppointmentView> appointments,
            List<AppointmentSlot> freeSlots, List<AppointmentView> systemCancelled) {
    }

    /**
     * An appointment of "Mi agenda", with the patient's active treatment (MEJ-08: its assessment opens with one click),
     * or null, and the therapy session registered from it (MEJ-10), or null.
     *
     * @param canRegisterSession the patient has an active treatment, the appointment has no session yet and it is
     *                           attended, or scheduled and already started
     */
    public record PhysioAppointment(Appointment appointment, String patientName, boolean hasClinicalRecord,
            Long activeTreatmentId, boolean canRecordAttendance, Long sessionId, boolean canRegisterSession) {
    }

    /** "Mi agenda": the week of the authenticated physiotherapist. */
    public record PhysioAgenda(ClinicWeek week, LocalDate today, PhysiotherapistSchedule schedule,
            List<PhysioAppointment> appointments) {
    }

    /**
     * The reception's agenda of the week: Monday to Saturday, of every active physiotherapist or of one.
     *
     * @param weekStart the Monday of the week; the current clinic week when null
     * @param staffId the physiotherapist's staff record, or null for all of them
     * @param includeSystemCancelled whether to add the appointments the system cancelled that week (TEC-17), also
     *        those of physiotherapists no longer active
     * @throws ec.rehabelite.shared.domain.InvalidRequestException if the week does not start on a Monday
     * @throws ResourceNotFoundException if the staff record is not a physiotherapist's
     */
    @Transactional(readOnly = true)
    public Agenda agenda(LocalDate weekStart, Long staffId, boolean includeSystemCancelled) {
        LocalDate today = ClinicCalendar.today(clock);
        LocalTime now = ClinicCalendar.timeNow(clock);
        ClinicWeek week = ClinicWeek.startingOn(weekStart, today);
        List<PhysiotherapistSchedule> all = schedules.all();
        if (staffId != null && all.stream().noneMatch(schedule -> schedule.staffId().equals(staffId))) {
            throw new ResourceNotFoundException(STAFF_NOT_FOUND);
        }
        Set<Long> active = staffDirectory.activePhysiotherapists().stream().map(StaffMember::id).collect(toSet());
        List<PhysiotherapistSchedule> shown = all.stream()
                .filter(schedule -> active.contains(schedule.userId()))
                .filter(schedule -> staffId == null || schedule.staffId().equals(staffId))
                .toList();
        List<Appointment> appointments = staffId == null
                ? repository.findBetween(week.start(), week.end(), VISIBLE)
                : repository.findOfStaffBetween(staffId, week.start(), week.end(), VISIBLE);
        List<Appointment> cancelled = !includeSystemCancelled ? List.of()
                : staffId == null ? repository.findSystemCancelledBetween(week.start(), week.end())
                : repository.findSystemCancelledOfStaffBetween(staffId, week.start(), week.end());
        List<Appointment> named = new ArrayList<>(appointments);
        named.addAll(cancelled);
        Map<Long, String> patientNames = patientNames(named);
        Map<Long, String> staffNames = all.stream()
                .collect(toMap(PhysiotherapistSchedule::staffId, PhysiotherapistSchedule::fullName));
        Duration duration = duration();
        List<AppointmentSlot> free = new ArrayList<>();
        for (PhysiotherapistSchedule schedule : shown) {
            for (LocalDate day : week.days()) {
                List<AppointmentSlot> busy = appointments.stream()
                        .filter(appointment -> appointment.getStaffRecordId().equals(schedule.staffId()))
                        .filter(appointment -> appointment.getAppointmentDate().equals(day))
                        .filter(appointment -> AppointmentRepository.BUSY.contains(appointment.getStatus()))
                        .map(Appointment::slot)
                        .toList();
                free.addAll(FreeSlots.of(schedule.staffId(), day, schedule.slotsOn(day.getDayOfWeek()), duration,
                        busy, today, now));
            }
        }
        return new Agenda(week, today, duration, shown, views(appointments, patientNames, staffNames), free,
                views(cancelled, patientNames, staffNames));
    }

    private static List<AppointmentView> views(List<Appointment> appointments, Map<Long, String> patientNames,
            Map<Long, String> staffNames) {
        return appointments.stream()
                .map(appointment -> new AppointmentView(appointment, patientNames.get(appointment.getPatientId()),
                        staffNames.get(appointment.getStaffRecordId())))
                .toList();
    }

    /**
     * "Mi agenda": the appointments of the week of the authenticated physiotherapist, whether each patient already has
     * a clinical record ("Crear historial" on an initial assessment, D31) and whether its attendance can be recorded.
     *
     * @throws ResourceNotFoundException if the account has no staff record
     */
    @Transactional(readOnly = true)
    public PhysioAgenda physioAgenda(LocalDate weekStart) {
        LocalDate today = ClinicCalendar.today(clock);
        LocalTime now = ClinicCalendar.timeNow(clock);
        ClinicWeek week = ClinicWeek.startingOn(weekStart, today);
        PhysiotherapistSchedule schedule = schedules.ofUser(currentUser().id())
                .orElseThrow(() -> new ResourceNotFoundException(NO_STAFF_RECORD));
        List<Appointment> appointments = repository.findOfStaffBetween(schedule.staffId(), week.start(), week.end(),
                VISIBLE);
        Map<Long, String> patientNames = patientNames(appointments);
        Set<Long> withRecord = appointments.isEmpty() ? Set.of()
                : clinicalRecordLookup.patientsWithRecord(patientIds(appointments));
        Map<Long, Long> activeTreatments = withRecord.isEmpty() ? Map.of()
                : clinicalRecordLookup.activeTreatments(withRecord);
        AppointmentSessionLinks links = sessionLinks.getIfAvailable();
        Map<Long, Long> sessions = appointments.isEmpty() || links == null ? Map.of()
                : links.sessionsOf(appointments.stream().map(Appointment::getId).toList());
        List<PhysioAppointment> rows = appointments.stream()
                .map(appointment -> {
                    Long treatmentId = activeTreatments.get(appointment.getPatientId());
                    Long sessionId = sessions.get(appointment.getId());
                    boolean started = appointment.hasStarted(today, now);
                    boolean attendable = appointment.getStatus() == AppointmentStatus.ATTENDED
                            || appointment.isScheduled() && started;
                    return new PhysioAppointment(appointment, patientNames.get(appointment.getPatientId()),
                            withRecord.contains(appointment.getPatientId()), treatmentId,
                            appointment.isScheduled() && started, sessionId,
                            treatmentId != null && sessionId == null && attendable);
                })
                .toList();
        return new PhysioAgenda(week, today, schedule, rows);
    }

    /**
     * Books a scheduled appointment. Audited as CREATE Appointment.
     *
     * @throws ResourceNotFoundException if the patient or the physiotherapist does not exist
     * @throws BusinessRuleException if the patient may not receive care, the physiotherapist is not active, the
     *         appointment is in the past or outside the schedule, or the patient has another appointment then
     * @throws ConflictException if the physiotherapist already has an appointment then
     */
    @Transactional
    public AppointmentView book(AppointmentCommand command) {
        // TEC-17: the patient row stays locked in share mode, so a revocation or an erasure waits for this booking
        patientConsents.lockCareAllowed(command.patientId());
        PhysiotherapistSchedule schedule = lockActivePhysiotherapist(command.staffId());
        AppointmentSlot slot = checkedSlot(schedule, command.date(), command.start(), command.patientId(), NONE);
        Appointment appointment = saveChecked(Appointment.book(command.patientId(), slot, command.type(),
                currentUser().id(), Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, ENTITY, appointment.getId());
        return view(appointment, schedule);
    }

    /**
     * Moves a future scheduled appointment to another slot or physiotherapist, or changes its type, checking every
     * rule of the booking again. The same values change nothing; a real change is audited as UPDATE Appointment.
     *
     * @throws ResourceNotFoundException if the appointment or the physiotherapist does not exist
     * @throws BusinessRuleException if the appointment is not scheduled or already started, or a rule of the booking
     *         fails
     * @throws ConflictException if the physiotherapist already has an appointment then
     */
    @Transactional
    public AppointmentView reschedule(Long id, AppointmentCommand command) {
        Appointment appointment = repository.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(APPOINTMENT_NOT_FOUND));
        if (!appointment.isScheduled()
                || appointment.hasStarted(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException(RESCHEDULE_NOT_ALLOWED);
        }
        AppointmentSlot requested = new AppointmentSlot(command.staffId(), command.date(), command.start(),
                command.start().plus(duration()));
        if (requested.equals(appointment.slot()) && command.type() == appointment.getType()) {
            return view(appointment, schedules.find(appointment.getStaffRecordId()).orElse(null));
        }
        patientConsents.lockCareAllowed(appointment.getPatientId());
        PhysiotherapistSchedule schedule = lockActivePhysiotherapist(command.staffId());
        AppointmentSlot slot = checkedSlot(schedule, command.date(), command.start(), appointment.getPatientId(),
                appointment.getId());
        AppointmentSlot previous = appointment.slot();
        appointment.reschedule(slot, command.type(), currentUser().id(), Instant.now(clock));
        saveChecked(appointment);
        auditLogService.record(AuditAction.UPDATE, ENTITY, appointment.getId());
        if (!previous.equals(slot)) {
            RescheduledAppointment change = new RescheduledAppointment(appointment.getId(), previous.staffId(),
                    previous.date(), previous.start(), previous.end(), slot.staffId(), slot.date(), slot.start(),
                    slot.end());
            lifecycle.orderedStream().forEach(extension -> extension.rescheduled(change));
        }
        return view(appointment, schedule);
    }

    /**
     * Changes the status of a scheduled appointment: the reception cancels it; the appointment's physiotherapist
     * records it as attended or as a no-show, from its start time. Audited as STATUS_CHANGE Appointment.
     *
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws ForbiddenOperationException if the user may not set that status on the appointment (403, audited)
     * @throws BusinessRuleException if the transition is not allowed
     */
    @Transactional
    public AppointmentView changeStatus(Long id, AppointmentStatus newStatus) {
        CurrentUser user = currentUser();
        Appointment appointment = repository.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(APPOINTMENT_NOT_FOUND));
        PhysiotherapistSchedule schedule = schedules.find(appointment.getStaffRecordId()).orElse(null);
        switch (newStatus) {
            case CANCELLED -> {
                if (user.role() != Role.ADMINISTRATOR) {
                    throw new ForbiddenOperationException(ONLY_RECEPTION_CANCELS);
                }
                if (!appointment.isScheduled()) {
                    throw new BusinessRuleException(CANCEL_NOT_ALLOWED);
                }
            }
            case ATTENDED, NO_SHOW -> {
                if (user.role() != Role.PHYSIOTHERAPIST) {
                    throw new ForbiddenOperationException(ONLY_PHYSIOTHERAPIST_ATTENDS);
                }
                if (schedule == null || !user.id().equals(schedule.userId())) {
                    log.info("Attendance denied appointmentId={} userId={}", id, user.id());
                    throw new ForbiddenOperationException(NOT_OWN_APPOINTMENT);
                }
                if (!appointment.isScheduled()) {
                    throw new BusinessRuleException(ATTENDANCE_NOT_ALLOWED);
                }
                if (!appointment.hasStarted(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
                    throw new BusinessRuleException(ATTENDANCE_TOO_EARLY);
                }
            }
            default -> throw new BusinessRuleException(TRANSITION_NOT_ALLOWED);
        }
        appointment.changeStatus(newStatus, user.id(), Instant.now(clock));
        auditLogService.record(AuditAction.STATUS_CHANGE, ENTITY, appointment.getId());
        if (newStatus == AppointmentStatus.CANCELLED) {
            List<Long> cancelled = List.of(appointment.getId());
            lifecycle.orderedStream().forEach(extension -> extension.cancelled(cancelled));
        }
        return view(appointment, schedule);
    }

    /**
     * Locks the physiotherapist's staff record, then checks it is active: a deactivation running at the same time
     * takes the same lock (TEC-17), so this booking either sees the account inactive or is cancelled by it.
     */
    private PhysiotherapistSchedule lockActivePhysiotherapist(Long staffId) {
        PhysiotherapistSchedule schedule = schedules.lockForBooking(staffId)
                .orElseThrow(() -> new ResourceNotFoundException(STAFF_NOT_FOUND));
        if (staffDirectory.findActivePhysiotherapist(schedule.userId()).isEmpty()) {
            throw new BusinessRuleException(STAFF_INACTIVE);
        }
        return schedule;
    }

    /** The slot of the appointment, once it passes every rule of the time (the patient's consent is checked apart). */
    private AppointmentSlot checkedSlot(PhysiotherapistSchedule schedule, LocalDate date, LocalTime start,
            Long patientId, Long excludedId) {
        LocalDate today = ClinicCalendar.today(clock);
        if (date.isBefore(today) || date.equals(today) && start.isBefore(ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException(IN_THE_PAST);
        }
        LocalTime end = start.plus(duration());
        if (!end.isAfter(start) || !schedule.covers(date.getDayOfWeek(), start, end)) {
            throw new BusinessRuleException(OUTSIDE_SCHEDULE);
        }
        if (repository.staffBusy(schedule.staffId(), date, start, end, excludedId, AppointmentRepository.BUSY)) {
            throw new ConflictException(SLOT_TAKEN, Map.of());
        }
        if (repository.patientBusy(patientId, date, start, end, excludedId, AppointmentRepository.BUSY)) {
            throw new BusinessRuleException(PATIENT_BUSY);
        }
        return new AppointmentSlot(schedule.staffId(), date, start, end);
    }

    /** Saves and flushes, so a violation of the EXCLUDE constraints of V12 becomes the answer of the rule it backs. */
    private Appointment saveChecked(Appointment appointment) {
        try {
            return repository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains("ex_appointments_staff_overlap")) {
                throw new ConflictException(SLOT_TAKEN, Map.of());
            }
            if (cause.contains("ex_appointments_patient_overlap")) {
                throw new BusinessRuleException(PATIENT_BUSY);
            }
            throw e;
        }
    }

    private AppointmentView view(Appointment appointment, PhysiotherapistSchedule schedule) {
        return new AppointmentView(appointment,
                patientDirectory.fullNames(List.of(appointment.getPatientId())).get(appointment.getPatientId()),
                schedule == null ? null : schedule.fullName());
    }

    private Map<Long, String> patientNames(List<Appointment> appointments) {
        return appointments.isEmpty() ? Map.of() : patientDirectory.fullNames(patientIds(appointments));
    }

    private static Collection<Long> patientIds(List<Appointment> appointments) {
        return appointments.stream().map(Appointment::getPatientId).collect(toSet());
    }

    private Duration duration() {
        return properties.appointments().defaultDuration();
    }

    private CurrentUser currentUser() {
        return currentUserProvider.currentUser()
                .orElseThrow(() -> new IllegalStateException("The agenda needs an authenticated user"));
    }

}
