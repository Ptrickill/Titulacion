package ec.rehabelite.appointments.application;

import ec.rehabelite.appointments.AppointmentLifecycle;
import ec.rehabelite.appointments.CancellationReason;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountDeactivated;
import ec.rehabelite.auth.CurrentUser;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.Role;
import ec.rehabelite.patients.CareRestriction;
import ec.rehabelite.patients.PatientCareRestricted;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orphan appointments (TEC-17): when a physiotherapist's account is deactivated, a patient's DATA_PROCESSING consent
 * is revoked or a patient's erasure is accepted, the scheduled appointments of that person that have not started are
 * cancelled in the same transaction, with the reason of the system. Appointments that already started, attended,
 * no-show and past ones are not touched. Each cancellation is audited as STATUS_CHANGE Appointment (one insert for
 * all), attributed to the user who made the change, and the {@link AppointmentLifecycle} extensions hear about it.
 * <p>
 * The listeners are synchronous and need the publisher's transaction. A deactivation takes the same lock on the staff
 * record as a booking ({@code lockForBooking}), and a booking checks that the physiotherapist is active after taking
 * it, so a booking that runs at the same time either fails or is cancelled here. The patient's side works the same way
 * with the patient row ({@code PatientConsents.lockBookingAllowed}, MEJ-16).
 */
@Service
@RequiredArgsConstructor
public class SystemCancellationService {

    static final String CHOOSE_ONE = "Indique un fisioterapeuta o un paciente, no ambos.";
    static final String RECEPTION_ONLY_PATIENTS =
            "La recepción solo consulta las citas de los pacientes.";

    private static final Logger log = LoggerFactory.getLogger(SystemCancellationService.class);

    private final AppointmentRepository repository;
    private final PhysiotherapistSchedules schedules;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ObjectProvider<AppointmentLifecycle> lifecycle;
    private final AssignedSpecialistService assignedSpecialists;
    private final Clock clock;

    /** A deactivated physiotherapist: its appointments that have not started are cancelled. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeactivated(AccountDeactivated event) {
        if (event.role() != Role.PHYSIOTHERAPIST) {
            return;
        }
        schedules.ofUser(event.userId()).map(PhysiotherapistSchedule::staffId).ifPresent(staffId -> {
            // The same lock as a booking: one running now commits first, and its appointment is found below
            schedules.lockForBooking(staffId);
            cancel(repository.findNotStartedOfStaffForUpdate(staffId, today(), now()),
                    CancellationReason.PHYSIOTHERAPIST_INACTIVE);
        });
    }

    /** A patient that can no longer receive care: its appointments that have not started are cancelled. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onPatientCareRestricted(PatientCareRestricted event) {
        CancellationReason reason = event.restriction() == CareRestriction.PATIENT_BLOCKED
                ? CancellationReason.PATIENT_BLOCKED
                : CancellationReason.CONSENT_REVOKED;
        cancel(repository.findNotStartedOfPatientForUpdate(event.patientId(), today(), now()), reason);
    }

    /**
     * How many appointments the change would cancel, for the notice before confirming it: of a physiotherapist (its
     * staff record) or of a patient. The reception asks only for patients; the operations director for both. Only a
     * number, so it is not audited.
     *
     * @throws InvalidRequestException unless exactly one of both is given
     * @throws ForbiddenOperationException if the reception asks for a physiotherapist (403, audited)
     */
    @Transactional(readOnly = true)
    public long preview(Long staffId, Long patientId) {
        if ((staffId == null) == (patientId == null)) {
            throw new InvalidRequestException(CHOOSE_ONE);
        }
        Role role = currentUserProvider.currentUser().map(CurrentUser::role).orElse(null);
        if (staffId != null && role != Role.OPERATIONS_DIRECTOR) {
            throw new ForbiddenOperationException(RECEPTION_ONLY_PATIENTS);
        }
        return staffId != null
                ? repository.countNotStartedOfStaff(staffId, today(), now())
                : repository.countNotStartedOfPatient(patientId, today(), now());
    }

    private void cancel(List<Appointment> appointments, CancellationReason reason) {
        if (appointments.isEmpty()) {
            return;
        }
        Long userId = currentUserProvider.currentUserId().orElse(null);
        Instant at = Instant.now(clock);
        appointments.forEach(appointment -> appointment.cancelBySystem(reason, userId, at));
        List<Long> ids = appointments.stream().map(Appointment::getId).toList();
        auditLogService.recordAll(AuditAction.STATUS_CHANGE, AppointmentService.ENTITY, ids);
        // MEJ-13: an assignment that came from a cancelled initial assessment passes to the next one, or is removed
        assignedSpecialists.cancelled(ids);
        lifecycle.orderedStream().forEach(extension -> extension.cancelled(ids));
        log.info("Appointments cancelled by the system count={} reason={} by={}", ids.size(), reason, userId);
    }

    private LocalDate today() {
        return ClinicCalendar.today(clock);
    }

    private LocalTime now() {
        return ClinicCalendar.timeNow(clock);
    }

}
