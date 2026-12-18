package ec.rehabelite.equipment.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.appointments.AppointmentLifecycle;
import ec.rehabelite.appointments.RescheduledAppointment;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import ec.rehabelite.equipment.domain.MaintenanceBlockRepository;
import ec.rehabelite.equipment.domain.ReleaseReason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The equipment reservations follow their appointment (MEJ-12, D75), in the transaction of its change:
 * <ul>
 * <li>a cancelled appointment, by the reception or by the system (TEC-17), releases them (APPOINTMENT_CANCELLED);</li>
 * <li>an appointment moved to another physiotherapist releases them (APPOINTMENT_RESCHEDULED);</li>
 * <li>moved with the same physiotherapist, each one moves by the same offset and is checked again (the unit available,
 * without maintenance then and not reserved by another appointment); the one that does not fit is released.</li>
 * </ul>
 * The units are locked in ascending id. The rescheduling is never refused: the reception does not see the equipment
 * calendar with the patient, so it would have no way out. Moved reservations are audited as UPDATE and released ones
 * as STATUS_CHANGE EquipmentReservation.
 */
@Component
@RequiredArgsConstructor
class EquipmentAppointmentLifecycle implements AppointmentLifecycle {

    private final EquipmentReservationRepository reservationRepository;
    private final EquipmentUnitRepository unitRepository;
    private final MaintenanceBlockRepository blockRepository;
    private final ReservationReleases releases;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelled(Collection<Long> appointmentIds) {
        if (appointmentIds.isEmpty()) {
            return;
        }
        releases.release(reservationRepository.findActiveOfAppointmentsForUpdate(appointmentIds),
                ReleaseReason.APPOINTMENT_CANCELLED);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int rescheduled(RescheduledAppointment change) {
        List<EquipmentReservation> reservations = reservationRepository
                .findActiveOfAppointmentsForUpdate(List.of(change.appointmentId()));
        if (reservations.isEmpty()) {
            return 0;
        }
        if (change.changedStaff()) {
            releases.release(reservations, ReleaseReason.APPOINTMENT_RESCHEDULED);
            return reservations.size();
        }
        Map<Long, EquipmentUnit> units = unitRepository.findAllForUpdate(reservations.stream()
                        .map(EquipmentReservation::getUnitId).distinct().sorted().toList()).stream()
                .collect(toMap(EquipmentUnit::getId, Function.identity()));
        Duration offset = Duration.between(change.previousStart(), change.start());
        Long userId = currentUserProvider.currentUserId().orElse(null);
        Instant now = Instant.now(clock);
        List<EquipmentReservation> moved = new ArrayList<>();
        List<EquipmentReservation> released = new ArrayList<>();
        for (EquipmentReservation reservation : reservations) {
            LocalTime start = reservation.getStartTime().plus(offset);
            LocalTime end = reservation.getEndTime().plus(offset);
            EquipmentUnit unit = units.get(reservation.getUnitId());
            boolean fits = unit.isAvailable() && start.isBefore(end)
                    && !blockRepository.existsPlannedOverlap(unit.getId(), change.date(), start, end)
                    // the other reservations of this appointment move with it, so they never block it
                    && !reservationRepository.existsActiveOverlap(unit.getId(), change.date(), start, end,
                            change.appointmentId());
            if (fits) {
                reservation.move(change.date(), start, end, userId, now);
                moved.add(reservation);
            } else {
                released.add(reservation);
            }
        }
        releases.release(released, ReleaseReason.APPOINTMENT_RESCHEDULED);
        if (!moved.isEmpty()) {
            auditLogService.recordAll(AuditAction.UPDATE, ReservationReleases.ENTITY,
                    moved.stream().map(EquipmentReservation::getId).toList());
        }
        return released.size();
    }

}
