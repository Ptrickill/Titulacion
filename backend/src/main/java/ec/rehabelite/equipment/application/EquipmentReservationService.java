package ec.rehabelite.equipment.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.appointments.AppointmentQueries;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.BookedAppointment;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.PatientContraindications;
import ec.rehabelite.clinicalrecords.PatientContraindications.PatientContraindicationView;
import ec.rehabelite.equipment.domain.ContraindicationMatrix;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.domain.MaintenanceBlockRepository;
import ec.rehabelite.equipment.domain.ReleaseReason;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.EquipmentType;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The physiotherapist's equipment reservations (MEJ-12, D74): for a window of one of its own appointments that has not
 * ended, a unit that is available, without maintenance then and not reserved by another appointment. When the patient
 * has a contraindication for the type of the unit (matrix D73), the reservation answers 422 with their codes until the
 * physiotherapist confirms them; the confirmation is kept and audited (CREATE ContraindicationOverride). The options
 * read the patient's contraindications and the plan, clinical data: they are audited as READ ClinicalRecord.
 */
@Service
@RequiredArgsConstructor
public class EquipmentReservationService {

    static final String OVERRIDE = "ContraindicationOverride";
    static final String CLINICAL_RECORD = "ClinicalRecord";
    static final String APPOINTMENT_NOT_FOUND = "La cita no existe.";
    static final String NOT_OWN_APPOINTMENT = "Solo el fisioterapeuta de la cita puede reservar equipos para ella.";
    static final String NOT_OWN_RESERVATION = "Solo el fisioterapeuta de la cita puede liberar su reserva.";
    static final String NOT_RESERVABLE = "Solo se reservan equipos para una cita agendada que aún no termina.";
    static final String UNIT_NOT_FOUND = "El equipo no existe.";
    static final String UNIT_MAINTENANCE = "El equipo está en mantenimiento. Elija otro.";
    static final String UNIT_OUT_OF_SERVICE = "El equipo está fuera de servicio. Elija otro.";
    static final String MAINTENANCE_THEN = "El equipo tiene un mantenimiento programado en ese horario. Elija otro.";
    static final String UNIT_TAKEN = "Ese equipo ya está reservado en ese horario. Elija otro.";
    static final String ALREADY_RESERVED = "Ese equipo ya está reservado para esta cita.";
    static final String RESERVATION_NOT_FOUND = "La reserva no existe.";
    static final String ALREADY_RELEASED = "La reserva ya fue liberada.";
    static final String ALREADY_ENDED = "La reserva ya terminó.";
    static final String NO_STAFF_RECORD = "Su cuenta no tiene un registro del personal.";

    private static final Logger log = LoggerFactory.getLogger(EquipmentReservationService.class);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final Long NO_APPOINTMENT = 0L;

    private final AppointmentQueries appointmentQueries;
    private final PhysiotherapistSchedules schedules;
    private final PatientContraindications patientContraindications;
    private final ClinicalRecordLookup clinicalRecordLookup;
    private final EquipmentUnitRepository unitRepository;
    private final MaintenanceBlockRepository blockRepository;
    private final EquipmentReservationRepository reservationRepository;
    private final ReservationReleases releases;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /** A reservation with its unit. */
    public record ReservationView(EquipmentReservation reservation, EquipmentUnit unit) {
    }

    /** A unit for the chosen window: whether it can be reserved and, if not, why ("Reservado de 09:00 a 09:30"). */
    public record UnitOption(EquipmentUnit unit, boolean available, String unavailableReason) {
    }

    /**
     * What the reservation dialog shows: the appointment and the window, the types of equipment of the plan, the
     * patient's contraindications and, by type, the ones that warn; every unit with its availability for the window
     * and the active reservations of the appointment.
     */
    public record Options(BookedAppointment appointment, LocalTime start, LocalTime end,
            Set<EquipmentType> suggestedTypes, List<Contraindication> contraindications,
            Map<EquipmentType, List<Contraindication>> warnings, List<UnitOption> units,
            List<ReservationView> reservations) {
    }

    /** A reservation to make: the unit, the window and whether the physiotherapist confirms the contraindications. */
    public record ReserveCommand(Long unitId, LocalTime start, LocalTime end, boolean contraindicationsConfirmed) {
    }

    /** The reservations of "Mi agenda" for the week. */
    public record WeekReservations(LocalDate weekStart, LocalDate weekEnd, List<ReservationView> reservations) {
    }

    /**
     * The options to reserve equipment for a window of an own appointment (the whole appointment by default). Audited
     * as READ ClinicalRecord when the patient has a clinical record (its contraindications and its plan are read).
     *
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws ForbiddenOperationException if it is another physiotherapist's (403, audited)
     * @throws BusinessRuleException if it is not scheduled or attended, it has ended, or the window is outside it
     */
    @Transactional
    public Options options(Long appointmentId, LocalTime start, LocalTime end) {
        BookedAppointment appointment = reservableAppointment(appointmentId);
        LocalTime from = start == null ? appointment.start() : start;
        LocalTime to = end == null ? appointment.end() : end;
        checkWindow(appointment, from, to);
        Optional<PatientContraindicationView> history = patientContraindications.of(appointment.patientId());
        Set<Contraindication> patient = history.map(PatientContraindicationView::contraindications).orElse(Set.of());
        Set<EquipmentType> suggested = clinicalRecordLookup.plannedEquipmentTypes(appointment.patientId());
        Map<EquipmentType, List<Contraindication>> warnings = new EnumMap<>(EquipmentType.class);
        for (EquipmentType type : EquipmentType.values()) {
            List<Contraindication> list = ContraindicationMatrix.warnings(type, patient);
            if (!list.isEmpty()) {
                warnings.put(type, list);
            }
        }
        List<EquipmentUnit> units = unitRepository.findAllOrdered();
        List<MaintenanceBlock> blocks = blockRepository.findPlannedBetween(appointment.date(), appointment.date());
        List<EquipmentReservation> reservations = reservationRepository.findActiveBetween(appointment.date(),
                appointment.date());
        List<UnitOption> options = units.stream()
                .map(unit -> option(unit, appointment, from, to, blocks, reservations))
                .toList();
        Map<Long, EquipmentUnit> byId = units.stream().collect(toMap(EquipmentUnit::getId, Function.identity()));
        List<ReservationView> own = reservations.stream()
                .filter(reservation -> reservation.getAppointmentId().equals(appointment.id()))
                .map(reservation -> new ReservationView(reservation, byId.get(reservation.getUnitId())))
                .toList();
        history.ifPresent(found -> auditLogService.record(AuditAction.READ, CLINICAL_RECORD,
                found.clinicalRecordId()));
        return new Options(appointment, from, to, suggested, patient.stream().sorted().toList(), warnings, options,
                own);
    }

    /**
     * Reserves a unit for a window of an own appointment. The unit stays locked while checking, so two reservations
     * of it run one after the other; {@code ex_equipment_reservations_overlap} (V20) is the backstop. Audited as
     * CREATE EquipmentReservation and, when a contraindication was confirmed, CREATE ContraindicationOverride.
     *
     * @throws ResourceNotFoundException if the appointment or the unit does not exist
     * @throws ForbiddenOperationException if the appointment is another physiotherapist's (403, audited)
     * @throws BusinessRuleException if the appointment cannot have reservations, the window is outside it, the unit
     *         is not available or already reserved for the appointment, or a contraindication was not confirmed
     *         (with the property {@code contraindications})
     * @throws ConflictException if the unit has maintenance or another reservation in the window
     */
    @Transactional
    public ReservationView reserve(Long appointmentId, ReserveCommand command) {
        BookedAppointment appointment = reservableAppointment(appointmentId);
        checkWindow(appointment, command.start(), command.end());
        EquipmentUnit unit = unitRepository.findForUpdate(command.unitId())
                .orElseThrow(() -> new ResourceNotFoundException(UNIT_NOT_FOUND));
        switch (unit.getStatus()) {
            case MAINTENANCE -> throw new BusinessRuleException(UNIT_MAINTENANCE);
            case OUT_OF_SERVICE -> throw new BusinessRuleException(UNIT_OUT_OF_SERVICE);
            case AVAILABLE -> {
                // can be reserved
            }
        }
        if (reservationRepository.existsActiveOfAppointmentAndUnit(appointment.id(), unit.getId())) {
            throw new BusinessRuleException(ALREADY_RESERVED);
        }
        if (blockRepository.existsPlannedOverlap(unit.getId(), appointment.date(), command.start(), command.end())) {
            throw new ConflictException(MAINTENANCE_THEN, Map.of());
        }
        if (reservationRepository.existsActiveOverlap(unit.getId(), appointment.date(), command.start(),
                command.end(), NO_APPOINTMENT)) {
            throw new ConflictException(UNIT_TAKEN, Map.of());
        }
        List<Contraindication> warnings = patientContraindications.of(appointment.patientId())
                .map(view -> ContraindicationMatrix.warnings(unit.getType(), view.contraindications()))
                .orElse(List.of());
        if (!warnings.isEmpty() && !command.contraindicationsConfirmed()) {
            throw new BusinessRuleException("El paciente tiene contraindicaciones para " + unit.getType().label()
                    + ": "
                    + String.join(", ", warnings.stream().map(Contraindication::label).toList())
                    + ". Confírmelas para reservar el equipo.",
                    Map.of("contraindications", warnings.stream().map(Contraindication::name).toList()));
        }
        Long userId = userId();
        EquipmentReservation reservation = saveChecked(EquipmentReservation.reserve(unit.getId(), appointment.id(),
                appointment.staffRecordId(), appointment.date(), command.start(), command.end(),
                !warnings.isEmpty(), userId, Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, ReservationReleases.ENTITY, reservation.getId());
        if (!warnings.isEmpty()) {
            auditLogService.record(AuditAction.CREATE, OVERRIDE, reservation.getId());
        }
        return new ReservationView(reservation, unit);
    }

    /**
     * Releases an own active reservation that has not ended (PHYSIOTHERAPIST). Audited as STATUS_CHANGE
     * EquipmentReservation.
     *
     * @throws ResourceNotFoundException if the reservation does not exist
     * @throws ForbiddenOperationException if it is of another physiotherapist's appointment (403, audited)
     * @throws BusinessRuleException if it was already released or has ended
     */
    @Transactional
    public ReservationView release(Long reservationId) {
        EquipmentReservation reservation = reservationRepository.findForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException(RESERVATION_NOT_FOUND));
        if (!reservation.getStaffRecordId().equals(ownStaffId().orElse(null))) {
            log.info("Equipment release denied reservationId={} userId={}", reservationId, userId());
            throw new ForbiddenOperationException(NOT_OWN_RESERVATION);
        }
        if (!reservation.isActive()) {
            throw new BusinessRuleException(ALREADY_RELEASED);
        }
        if (reservation.hasEnded(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException(ALREADY_ENDED);
        }
        releases.release(List.of(reservation), ReleaseReason.PHYSIOTHERAPIST);
        return new ReservationView(reservation, unitRepository.findById(reservation.getUnitId()).orElseThrow());
    }

    /**
     * The active reservations of an own appointment, by hour (the SOAP session preselects their units). Not audited:
     * a unit and its hours.
     *
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws ForbiddenOperationException if it is another physiotherapist's (403, audited)
     */
    @Transactional
    public List<ReservationView> ofAppointment(Long appointmentId) {
        BookedAppointment appointment = ownAppointment(appointmentId);
        List<EquipmentReservation> reservations = reservationRepository.findActiveOfAppointment(appointment.id());
        return withUnits(reservations);
    }

    /**
     * The reservations of the authenticated physiotherapist's appointments in a clinic week (Monday to Saturday; the
     * current one by default, the next one on a Sunday): the active ones and the ones released by maintenance, by the
     * unit out of use or by a rescheduling. Not audited.
     *
     * @throws InvalidRequestException if the week does not start on a Monday
     * @throws ResourceNotFoundException if the account has no staff record
     */
    @Transactional(readOnly = true)
    public WeekReservations week(LocalDate weekStart) {
        LocalDate monday = weekStart == null ? currentMonday() : weekStart;
        if (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new InvalidRequestException("La semana debe empezar un lunes.");
        }
        Long staffId = ownStaffId().orElseThrow(() -> new ResourceNotFoundException(NO_STAFF_RECORD));
        LocalDate saturday = monday.plusDays(5);
        return new WeekReservations(monday, saturday,
                withUnits(reservationRepository.findShownOfStaffBetween(staffId, monday, saturday)));
    }

    /** Every unit, for the SOAP session's choice of the unit used. Not audited. */
    @Transactional(readOnly = true)
    public List<EquipmentUnit> catalog() {
        return unitRepository.findAllOrdered();
    }

    private UnitOption option(EquipmentUnit unit, BookedAppointment appointment, LocalTime from, LocalTime to,
            List<MaintenanceBlock> blocks, List<EquipmentReservation> reservations) {
        if (!unit.isAvailable()) {
            return new UnitOption(unit, false, unit.getStatus().label());
        }
        Optional<MaintenanceBlock> block = blocks.stream()
                .filter(candidate -> candidate.getUnitId().equals(unit.getId()))
                .filter(candidate -> candidate.overlaps(appointment.date(), from, to))
                .findFirst();
        if (block.isPresent()) {
            return new UnitOption(unit, false, "Mantenimiento de " + HOUR.format(block.get().getStartTime()) + " a "
                    + HOUR.format(block.get().getEndTime()));
        }
        if (reservations.stream().anyMatch(reservation -> reservation.getUnitId().equals(unit.getId())
                && reservation.getAppointmentId().equals(appointment.id()))) {
            return new UnitOption(unit, false, "Ya reservado para esta cita");
        }
        Optional<EquipmentReservation> taken = reservations.stream()
                .filter(reservation -> reservation.getUnitId().equals(unit.getId()))
                .filter(reservation -> reservation.overlaps(appointment.date(), from, to))
                .findFirst();
        return taken.map(reservation -> new UnitOption(unit, false, "Reservado de "
                        + HOUR.format(reservation.getStartTime()) + " a " + HOUR.format(reservation.getEndTime())))
                .orElseGet(() -> new UnitOption(unit, true, null));
    }

    /** The own appointment, locked in share mode, that can still have reservations: scheduled or attended, not ended. */
    private BookedAppointment reservableAppointment(Long appointmentId) {
        BookedAppointment appointment = ownAppointment(appointmentId);
        boolean reservableStatus = appointment.status() == AppointmentStatus.SCHEDULED
                || appointment.status() == AppointmentStatus.ATTENDED;
        if (!reservableStatus || appointment.hasEnded(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException(NOT_RESERVABLE);
        }
        return appointment;
    }

    private BookedAppointment ownAppointment(Long appointmentId) {
        BookedAppointment appointment = appointmentQueries.lockForEquipment(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(APPOINTMENT_NOT_FOUND));
        if (!appointment.staffRecordId().equals(ownStaffId().orElse(null))) {
            log.info("Equipment of an appointment denied appointmentId={} userId={}", appointmentId, userId());
            throw new ForbiddenOperationException(NOT_OWN_APPOINTMENT);
        }
        return appointment;
    }

    /** The window inside the appointment and not ended. */
    private void checkWindow(BookedAppointment appointment, LocalTime start, LocalTime end) {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new InvalidRequestException("La hora de inicio debe ser anterior a la de fin.");
        }
        if (start.isBefore(appointment.start()) || end.isAfter(appointment.end())) {
            throw new BusinessRuleException("La reserva debe quedar dentro del horario de la cita, de "
                    + HOUR.format(appointment.start()) + " a " + HOUR.format(appointment.end()) + ".");
        }
        if (appointment.date().equals(ClinicCalendar.today(clock))
                && !end.isAfter(ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException("La reserva no puede terminar en una hora que ya pasó.");
        }
    }

    private List<ReservationView> withUnits(List<EquipmentReservation> reservations) {
        if (reservations.isEmpty()) {
            return List.of();
        }
        Map<Long, EquipmentUnit> units = unitRepository.findAllById(reservations.stream()
                        .map(EquipmentReservation::getUnitId).distinct().toList()).stream()
                .collect(toMap(EquipmentUnit::getId, Function.identity()));
        return reservations.stream()
                .map(reservation -> new ReservationView(reservation, units.get(reservation.getUnitId())))
                .toList();
    }

    /** Saves and flushes, so an overlap taken at the same time becomes the 409 of the rule. */
    private EquipmentReservation saveChecked(EquipmentReservation reservation) {
        try {
            return reservationRepository.saveAndFlush(reservation);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("ex_equipment_reservations_overlap")) {
                throw new ConflictException(UNIT_TAKEN, Map.of());
            }
            throw e;
        }
    }

    private LocalDate currentMonday() {
        LocalDate today = ClinicCalendar.today(clock);
        return today.getDayOfWeek() == DayOfWeek.SUNDAY ? today.plusDays(1)
                : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private Optional<Long> ownStaffId() {
        return schedules.ofUser(userId()).map(PhysiotherapistSchedule::staffId);
    }

    private Long userId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("The equipment reservations need an authenticated user"));
    }

}
