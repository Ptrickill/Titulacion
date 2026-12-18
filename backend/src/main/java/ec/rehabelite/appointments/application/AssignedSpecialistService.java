package ec.rehabelite.appointments.application;

import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.appointments.domain.AssignedSpecialist;
import ec.rehabelite.appointments.domain.AssignedSpecialistRepository;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.AssignedPatients;
import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.clinicalrecords.OpenTreatment;
import ec.rehabelite.clinicalrecords.TreatmentOpened;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.staff.PatientSpecialists;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The assigned specialist of the patients (MEJ-13, D89–D91). Booking an initial assessment assigns its physiotherapist
 * to a patient without an open treatment; rescheduling it with another physiotherapist moves the assignment;
 * cancelling it (by the reception or by the system) passes the assignment to the patient's next scheduled initial
 * assessment, or removes it; a no-show keeps it. Opening a treatment removes it ({@link TreatmentOpened}): from then
 * on the responsible of the treatment is the specialist. Implements {@link AssignedPatients} ("Mis Pacientes") and
 * {@link PatientSpecialists} (the reception's registry), so neither {@code clinicalrecords} nor {@code staff} depend on
 * this module. Changes run in the caller's transaction and are not audited apart: the appointment change is.
 */
@Service
@RequiredArgsConstructor
public class AssignedSpecialistService implements AssignedPatients, PatientSpecialists {

    private static final Logger log = LoggerFactory.getLogger(AssignedSpecialistService.class);

    private final AssignedSpecialistRepository repository;
    private final AppointmentRepository appointments;
    private final ClinicalRecordLookup clinicalRecordLookup;
    private final PhysiotherapistSchedules schedules;
    private final StaffDirectory staffDirectory;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Set<Long> assignedTo(Long physiotherapistId) {
        return new HashSet<>(repository.findPatientIdsOf(physiotherapistId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> assignedSpecialists(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        return repository.findByPatientIdIn(patientIds).stream()
                .collect(Collectors.toMap(AssignedSpecialist::getPatientId, AssignedSpecialist::getPhysiotherapistId));
    }

    /**
     * The responsible of the open treatment or, without one, the assigned physiotherapist: three statements (open
     * treatments, assignments and names), whatever the number of patients.
     */
    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> namesOf(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, OpenTreatment> open = clinicalRecordLookup.openTreatments(patientIds);
        Map<Long, Long> assigned = assignedSpecialists(patientIds);
        Map<Long, Long> specialists = new HashMap<>();
        for (Long patientId : patientIds) {
            OpenTreatment treatment = open.get(patientId);
            Long specialist = treatment != null && treatment.responsibleId() != null
                    ? treatment.responsibleId()
                    : assigned.get(patientId);
            if (specialist != null) {
                specialists.put(patientId, specialist);
            }
        }
        if (specialists.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = staffDirectory.fullNames(new HashSet<>(specialists.values()));
        Map<Long, String> result = new HashMap<>();
        specialists.forEach((patientId, userId) -> {
            String name = names.get(userId);
            if (name != null) {
                result.put(patientId, name);
            }
        });
        return result;
    }

    /** The staff record of the patient's assigned physiotherapist (D94: the suggested one of an initial assessment). */
    @Transactional(readOnly = true)
    public Optional<Long> assignedStaffRecord(Long patientId) {
        return repository.findById(patientId).map(AssignedSpecialist::getStaffRecordId);
    }

    /** A treatment was opened: the responsible of the treatment is now the specialist (D90). */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTreatmentOpened(TreatmentOpened event) {
        repository.findById(event.patientId()).ifPresent(assigned -> {
            repository.delete(assigned);
            log.info("Assigned specialist removed patientId={} treatmentId={}", event.patientId(),
                    event.treatmentId());
        });
    }

    /** A booked initial assessment assigns its physiotherapist, unless the patient already has an open treatment. */
    void booked(Appointment appointment, PhysiotherapistSchedule schedule) {
        if (appointment.getType() != AppointmentType.INITIAL_ASSESSMENT
                || !clinicalRecordLookup.openTreatments(List.of(appointment.getPatientId())).isEmpty()) {
            return;
        }
        assign(appointment, schedule.userId());
    }

    /**
     * A rescheduled appointment: an initial assessment takes (or keeps) the assignment with its physiotherapist now;
     * one that is no longer an initial assessment gives it to the next one, or removes it.
     */
    void rescheduled(Appointment appointment, PhysiotherapistSchedule schedule) {
        Optional<AssignedSpecialist> current = repository.findById(appointment.getPatientId());
        boolean pointsHere = current.map(a -> a.getAppointmentId().equals(appointment.getId())).orElse(false);
        if (appointment.getType() == AppointmentType.INITIAL_ASSESSMENT) {
            if (pointsHere || current.isEmpty()) {
                booked(appointment, schedule);
            }
        } else if (pointsHere) {
            passToNext(appointment.getPatientId());
        }
    }

    /** Cancelled appointments: each assignment that came from one of them passes to the next one, or is removed. */
    void cancelled(Collection<Long> appointmentIds) {
        if (appointmentIds.isEmpty()) {
            return;
        }
        repository.findByAppointmentIdIn(appointmentIds)
                .forEach(assigned -> passToNext(assigned.getPatientId()));
    }

    /** The patient's next scheduled initial assessment that has not ended takes the assignment; without one, none. */
    private void passToNext(Long patientId) {
        Optional<Appointment> next = appointments.findUpcomingOfPatient(patientId, ClinicCalendar.today(clock),
                ClinicCalendar.timeNow(clock)).stream()
                .filter(appointment -> appointment.getType() == AppointmentType.INITIAL_ASSESSMENT)
                .findFirst();
        Optional<PhysiotherapistSchedule> schedule = next.flatMap(a -> schedules.find(a.getStaffRecordId()));
        if (next.isPresent() && schedule.isPresent()) {
            assign(next.get(), schedule.get().userId());
            return;
        }
        repository.findById(patientId).ifPresent(assigned -> {
            repository.delete(assigned);
            log.info("Assigned specialist removed patientId={}", patientId);
        });
    }

    private void assign(Appointment appointment, Long physiotherapistId) {
        Instant now = Instant.now(clock);
        AssignedSpecialist assigned = repository.findById(appointment.getPatientId())
                .map(existing -> {
                    existing.assignTo(appointment.getStaffRecordId(), physiotherapistId, appointment.getId(), now);
                    return existing;
                })
                .orElseGet(() -> repository.save(AssignedSpecialist.of(appointment.getPatientId(),
                        appointment.getStaffRecordId(), physiotherapistId, appointment.getId(), now)));
        log.info("Specialist assigned patientId={} staffId={} appointmentId={}", assigned.getPatientId(),
                assigned.getStaffRecordId(), assigned.getAppointmentId());
    }

}
