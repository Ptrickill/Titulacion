package ec.rehabelite.appointments.application;

import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentRepository;
import ec.rehabelite.appointments.domain.AppointmentSlot;
import ec.rehabelite.appointments.domain.ClinicWeek;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.auth.StaffMember;
import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.patients.PatientCard;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import ec.rehabelite.staff.ScheduleSlot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Synthetic appointments of the current clinic week for the {@code dev} profile (MEJ-07, D33). The week moves, so
 * they cannot live in the repeatable SQL seed: at startup, if the week has no appointments, each active
 * physiotherapist gets two appointments on every day of its schedule (at the start of its first slot and two
 * appointments later, so free slots remain), with the patients that may receive care. Past days are attended, with
 * an occasional no-show; the rest stay scheduled. A patient without a clinical record starts with an initial
 * assessment. Running it again on the same week changes nothing.
 */
@Component
@Profile("dev")
@Order(DevSeedAppointmentsInitializer.ORDER)
class DevSeedAppointmentsInitializer implements ApplicationRunner {

    /** Before the equipment's seed (MEJ-12), which reserves units in these appointments. */
    static final int ORDER = 100;

    private static final Logger log = LoggerFactory.getLogger(DevSeedAppointmentsInitializer.class);

    private final AppointmentRepository repository;
    private final AssignedSpecialistService assignedSpecialists;
    private final PhysiotherapistSchedules schedules;
    private final StaffDirectory staffDirectory;
    private final PatientDirectory patientDirectory;
    private final PatientConsents patientConsents;
    private final ClinicalRecordLookup clinicalRecordLookup;
    private final AppProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    DevSeedAppointmentsInitializer(AppointmentRepository repository, AssignedSpecialistService assignedSpecialists,
            PhysiotherapistSchedules schedules,
            StaffDirectory staffDirectory, PatientDirectory patientDirectory, PatientConsents patientConsents,
            ClinicalRecordLookup clinicalRecordLookup, AppProperties properties,
            TransactionTemplate transactionTemplate, Clock clock) {
        this.repository = repository;
        this.assignedSpecialists = assignedSpecialists;
        this.schedules = schedules;
        this.staffDirectory = staffDirectory;
        this.patientDirectory = patientDirectory;
        this.patientConsents = patientConsents;
        this.clinicalRecordLookup = clinicalRecordLookup;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        ClinicWeek week = ClinicWeek.of(ClinicCalendar.today(clock));
        if (repository.existsByAppointmentDateBetween(week.start(), week.end())) {
            return;
        }
        // Each consent check runs in its own transaction: a patient without consent rolls back only its own check
        List<Long> patients = careAllowedPatients();
        if (patients.isEmpty()) {
            return;
        }
        Integer created = transactionTemplate.execute(status -> seed(week, patients));
        log.info("Dev seed appointments created={}", created);
    }

    private int seed(ClinicWeek week, List<Long> patients) {
        LocalDate today = ClinicCalendar.today(clock);
        Set<Long> active = staffDirectory.activePhysiotherapists().stream().map(StaffMember::id).collect(toSet());
        Set<Long> withRecord = new HashSet<>(clinicalRecordLookup.patientsWithRecord(patients));
        Duration duration = properties.appointments().defaultDuration();
        Instant createdAt = Instant.now(clock);
        List<Appointment> appointments = new ArrayList<>();
        int next = 0;
        for (PhysiotherapistSchedule schedule : schedules.all()) {
            if (!active.contains(schedule.userId())) {
                continue;
            }
            for (LocalDate day : week.days()) {
                List<ScheduleSlot> slots = schedule.slotsOn(day.getDayOfWeek());
                if (slots.isEmpty()) {
                    continue;
                }
                ScheduleSlot slot = slots.getFirst();
                for (LocalTime start : List.of(slot.start(), slot.start().plus(duration.multipliedBy(2)))) {
                    LocalTime end = start.plus(duration);
                    if (end.isAfter(slot.end())) {
                        continue;
                    }
                    Long patientId = freePatient(patients, next, appointments, day, start, end);
                    if (patientId == null) {
                        continue;
                    }
                    next = patients.indexOf(patientId) + 1;
                    AppointmentType type = withRecord.add(patientId) ? AppointmentType.INITIAL_ASSESSMENT
                            : AppointmentType.FOLLOW_UP;
                    Appointment appointment = Appointment.book(patientId,
                            new AppointmentSlot(schedule.staffId(), day, start, end), type, null, createdAt);
                    if (day.isBefore(today)) {
                        appointment.changeStatus(appointments.size() % 5 == 4 ? AppointmentStatus.NO_SHOW
                                : AppointmentStatus.ATTENDED, schedule.userId(), createdAt);
                    }
                    appointments.add(appointment);
                }
            }
        }
        repository.saveAll(appointments);
        // MEJ-13: each initial assessment assigns its physiotherapist, as a booking of the reception does
        Map<Long, PhysiotherapistSchedule> byStaff = schedules.all().stream()
                .collect(toMap(PhysiotherapistSchedule::staffId, schedule -> schedule));
        appointments.stream()
                .filter(appointment -> appointment.getType() == AppointmentType.INITIAL_ASSESSMENT)
                .forEach(appointment -> assignedSpecialists.booked(appointment,
                        byStaff.get(appointment.getStaffRecordId())));
        return appointments.size();
    }

    private List<Long> careAllowedPatients() {
        List<Long> allowed = new ArrayList<>();
        for (PatientCard patient : patientDirectory.search("", PageRequest.of(0, 50)).getContent()) {
            try {
                patientConsents.checkCareAllowed(patient.id());
                allowed.add(patient.id());
            } catch (BusinessRuleException e) {
                // Without consent or blocked: no appointments
            }
        }
        return allowed;
    }

    /** The next patient, from the given position, without another appointment at that time; null if none is free. */
    private static Long freePatient(List<Long> patients, int from, List<Appointment> booked, LocalDate day,
            LocalTime start, LocalTime end) {
        for (int i = 0; i < patients.size(); i++) {
            Long candidate = patients.get((from + i) % patients.size());
            boolean busy = booked.stream().anyMatch(other -> other.getPatientId().equals(candidate)
                    && other.getAppointmentDate().equals(day)
                    && AppointmentSlot.overlaps(start, end, other.getStartTime(), other.getEndTime()));
            if (!busy) {
                return candidate;
            }
        }
        return null;
    }

}
