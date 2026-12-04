package ec.rehabelite.equipment.application;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toMap;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository.UnitCount;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitData;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import ec.rehabelite.equipment.domain.EquipmentUnitStatus;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.domain.MaintenanceBlockRepository;
import ec.rehabelite.equipment.domain.ReleaseReason;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The operations director's catalog of equipment (MEJ-12): units, their status and their maintenance blocks. A change
 * of status or a block that falls on active reservations answers 422 with how many; confirmed
 * ({@code releaseReservations}), it releases them with their reason (D76) and "Mi agenda" shows it. Every change is
 * audited; the reads are not (no clinical data).
 */
@Service
@RequiredArgsConstructor
public class EquipmentCatalogService {

    static final String UNIT = "EquipmentUnit";
    static final String BLOCK = "EquipmentMaintenanceBlock";
    static final String UNIT_NOT_FOUND = "El equipo no existe.";
    static final String CODE_TAKEN = "Ya existe un equipo con ese código.";
    static final String BLOCK_NOT_FOUND = "El mantenimiento no existe.";

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    private final EquipmentUnitRepository unitRepository;
    private final MaintenanceBlockRepository blockRepository;
    private final EquipmentReservationRepository reservationRepository;
    private final ReservationReleases releases;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final AppProperties properties;
    private final Clock clock;

    /**
     * A unit with its planned maintenance from today on and how many active reservations it has that have not ended.
     */
    public record UnitView(EquipmentUnit unit, List<MaintenanceBlock> upcomingBlocks, long upcomingReservations) {
    }

    /** A maintenance block to plan: a window of one clinic day and a short operational reason. */
    public record BlockCommand(LocalDate date, LocalTime start, LocalTime end, String reason,
            boolean releaseReservations) {
    }

    /** What a change released: the unit or the block, and how many reservations. */
    public record ChangeResult<T>(T value, int releasedReservations) {
    }

    /** The catalog, by type and code: three statements (units, upcoming blocks and the count of reservations). */
    @Transactional(readOnly = true)
    public List<UnitView> units() {
        LocalDate today = ClinicCalendar.today(clock);
        List<EquipmentUnit> units = unitRepository.findAllOrdered();
        Map<Long, List<MaintenanceBlock>> blocks = blockRepository.findPlannedFrom(today).stream()
                .filter(block -> !block.hasEnded(today, ClinicCalendar.timeNow(clock)))
                .collect(groupingBy(MaintenanceBlock::getUnitId));
        Map<Long, Long> reservations = reservationRepository
                .countUpcomingByUnit(today, ClinicCalendar.timeNow(clock)).stream()
                .collect(toMap(UnitCount::getUnitId, UnitCount::getTotal));
        return units.stream()
                .map(unit -> new UnitView(unit, blocks.getOrDefault(unit.getId(), List.of()),
                        reservations.getOrDefault(unit.getId(), 0L)))
                .toList();
    }

    /**
     * Adds a unit, available. Audited as CREATE EquipmentUnit.
     *
     * @throws ConflictException if another unit has the code
     */
    @Transactional
    public UnitView create(EquipmentUnitData data) {
        if (unitRepository.existsByCode(data.code())) {
            throw codeTaken();
        }
        EquipmentUnit unit = saveChecked(EquipmentUnit.create(data, userId(), Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, UNIT, unit.getId());
        return new UnitView(unit, List.of(), 0);
    }

    /**
     * Changes the name, the code or the type of a unit. The same data changes nothing; a real change is audited as
     * UPDATE EquipmentUnit.
     *
     * @throws ResourceNotFoundException if the unit does not exist
     * @throws ConflictException if another unit has the code
     * @throws BusinessRuleException if the type changes while the unit has upcoming reservations
     */
    @Transactional
    public UnitView update(Long id, EquipmentUnitData data) {
        EquipmentUnit unit = unitRepository.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(UNIT_NOT_FOUND));
        if (unitRepository.existsByCodeAndIdNot(data.code(), id)) {
            throw codeTaken();
        }
        LocalDate today = ClinicCalendar.today(clock);
        List<EquipmentReservation> upcoming = reservationRepository.findUpcomingActiveOfUnitForUpdate(id, today,
                ClinicCalendar.timeNow(clock));
        if (data.type() != unit.getType() && !upcoming.isEmpty()) {
            throw new BusinessRuleException(
                    "El equipo tiene " + reservations(upcoming.size()) + ": no se puede cambiar su tipo.",
                    Map.of("affectedReservations", upcoming.size()));
        }
        if (unit.update(data, userId(), Instant.now(clock))) {
            saveChecked(unit);
            auditLogService.record(AuditAction.UPDATE, UNIT, unit.getId());
        }
        return view(unit, upcoming.size());
    }

    /**
     * Changes the status of a unit. Taking it out of use with active reservations that have not ended answers 422
     * with their count unless confirmed; confirmed, it releases them (UNIT_UNAVAILABLE). The current status changes
     * nothing. Audited as STATUS_CHANGE EquipmentUnit, and each released reservation as STATUS_CHANGE
     * EquipmentReservation.
     *
     * @throws ResourceNotFoundException if the unit does not exist
     * @throws BusinessRuleException if it has reservations to release and the release was not confirmed
     */
    @Transactional
    public ChangeResult<UnitView> changeStatus(Long id, EquipmentUnitStatus status, boolean releaseReservations) {
        EquipmentUnit unit = unitRepository.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(UNIT_NOT_FOUND));
        List<EquipmentReservation> upcoming = reservationRepository.findUpcomingActiveOfUnitForUpdate(id,
                ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock));
        if (status == unit.getStatus()) {
            return new ChangeResult<>(view(unit, upcoming.size()), 0);
        }
        int released = 0;
        if (status != EquipmentUnitStatus.AVAILABLE && !upcoming.isEmpty()) {
            if (!releaseReservations) {
                throw new BusinessRuleException("El equipo tiene " + reservations(upcoming.size())
                        + ". Confirme para liberarlas.", Map.of("affectedReservations", upcoming.size()));
            }
            releases.release(upcoming, ReleaseReason.UNIT_UNAVAILABLE);
            released = upcoming.size();
        }
        unit.changeStatus(status, userId(), Instant.now(clock));
        auditLogService.record(AuditAction.STATUS_CHANGE, UNIT, unit.getId());
        return new ChangeResult<>(view(unit, upcoming.size() - released), released);
    }

    /**
     * Plans a maintenance block of a unit: one clinic day (Monday to Saturday), inside the clinic's hours, not in the
     * past and without overlapping another planned block. Active reservations in the window answer 422 with their
     * count unless confirmed; confirmed, they are released (MAINTENANCE). Audited as CREATE EquipmentMaintenanceBlock,
     * and each released reservation as STATUS_CHANGE EquipmentReservation.
     *
     * @throws ResourceNotFoundException if the unit does not exist
     * @throws InvalidRequestException if the window is not a valid one of a clinic day
     * @throws BusinessRuleException if it is in the past, overlaps a block, or has reservations to release
     */
    @Transactional
    public ChangeResult<MaintenanceBlock> planMaintenance(Long unitId, BlockCommand command) {
        EquipmentUnit unit = unitRepository.findForUpdate(unitId)
                .orElseThrow(() -> new ResourceNotFoundException(UNIT_NOT_FOUND));
        checkWindow(command.date(), command.start(), command.end());
        String reason = command.reason() == null ? "" : command.reason().strip();
        if (reason.isEmpty() || reason.length() > 150) {
            throw new InvalidRequestException("Indique el motivo del mantenimiento, hasta 150 caracteres.");
        }
        LocalDate today = ClinicCalendar.today(clock);
        if (command.date().isBefore(today)
                || command.date().equals(today) && !command.end().isAfter(ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException("No se puede programar un mantenimiento en una fecha u hora que ya pasó.");
        }
        if (blockRepository.existsPlannedOverlap(unit.getId(), command.date(), command.start(), command.end())) {
            throw new BusinessRuleException("Ya hay un mantenimiento programado que se cruza con ese horario.");
        }
        List<EquipmentReservation> affected = reservationRepository.findActiveOverlappingForUpdate(unit.getId(),
                command.date(), command.start(), command.end());
        if (!affected.isEmpty() && !command.releaseReservations()) {
            throw new BusinessRuleException("El mantenimiento se cruza con " + reservations(affected.size())
                    + ". Confirme para liberarlas.", Map.of("affectedReservations", affected.size()));
        }
        releases.release(affected, ReleaseReason.MAINTENANCE);
        MaintenanceBlock block = blockRepository.save(MaintenanceBlock.plan(unit.getId(), command.date(),
                command.start(), command.end(), reason, userId(), Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, BLOCK, block.getId());
        return new ChangeResult<>(block, affected.size());
    }

    /**
     * Cancels a planned maintenance block that has not ended. Audited as STATUS_CHANGE EquipmentMaintenanceBlock. The
     * reservations it released stay released.
     *
     * @throws ResourceNotFoundException if the block does not exist
     * @throws BusinessRuleException if it was already cancelled or has ended
     */
    @Transactional
    public MaintenanceBlock cancelMaintenance(Long blockId) {
        MaintenanceBlock block = blockRepository.findById(blockId)
                .orElseThrow(() -> new ResourceNotFoundException(BLOCK_NOT_FOUND));
        unitRepository.findForUpdate(block.getUnitId());
        if (block.isCancelled()) {
            throw new BusinessRuleException("El mantenimiento ya fue cancelado.");
        }
        if (block.hasEnded(ClinicCalendar.today(clock), ClinicCalendar.timeNow(clock))) {
            throw new BusinessRuleException("El mantenimiento ya terminó.");
        }
        block.cancel(userId(), Instant.now(clock));
        auditLogService.record(AuditAction.STATUS_CHANGE, BLOCK, block.getId());
        return block;
    }

    /** A window of one clinic day: Monday to Saturday, start before end, inside the clinic's hours. */
    private void checkWindow(LocalDate date, LocalTime start, LocalTime end) {
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            throw new InvalidRequestException("El mantenimiento se programa de lunes a sábado.");
        }
        if (!start.isBefore(end)) {
            throw new InvalidRequestException("La hora de inicio debe ser anterior a la de fin.");
        }
        LocalTime opening = properties.clinic().openingTime();
        LocalTime closing = properties.clinic().closingTime();
        if (start.isBefore(opening) || end.isAfter(closing)) {
            throw new InvalidRequestException("El mantenimiento debe quedar dentro de la jornada de la clínica, de "
                    + HOUR.format(opening) + " a " + HOUR.format(closing) + ".");
        }
    }

    private UnitView view(EquipmentUnit unit, long upcomingReservations) {
        LocalDate today = ClinicCalendar.today(clock);
        LocalTime now = ClinicCalendar.timeNow(clock);
        return new UnitView(unit, blockRepository.findPlannedFrom(today).stream()
                .filter(block -> block.getUnitId().equals(unit.getId()))
                .filter(block -> !block.hasEnded(today, now))
                .toList(), upcomingReservations);
    }

    /** Saves and flushes, so a unique code taken at the same time becomes the 409 of the rule. */
    private EquipmentUnit saveChecked(EquipmentUnit unit) {
        try {
            return unitRepository.saveAndFlush(unit);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_equipment_units_code")) {
                throw codeTaken();
            }
            throw e;
        }
    }

    private static ConflictException codeTaken() {
        return new ConflictException(CODE_TAKEN, Map.of("field", "code"));
    }

    static String reservations(int count) {
        return count == 1 ? "1 reserva activa" : count + " reservas activas";
    }

    private Long userId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("The equipment catalog needs an authenticated user"));
    }

}
