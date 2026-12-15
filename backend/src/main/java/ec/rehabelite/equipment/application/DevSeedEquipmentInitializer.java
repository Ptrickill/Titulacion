package ec.rehabelite.equipment.application;

import ec.rehabelite.appointments.AppointmentQueries;
import ec.rehabelite.appointments.BookedAppointment;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitData;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import ec.rehabelite.equipment.domain.EquipmentUnitStatus;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.domain.MaintenanceBlockRepository;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.EquipmentType;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Synthetic equipment for the {@code dev} profile (MEJ-12, D80), after the appointments of the week
 * ({@code DevSeedAppointmentsInitializer}, order 100): fourteen units of the thirteen types (since MEJ-18, one of each
 * new type; a database seeded before receives the missing codes), one of them in maintenance, a
 * maintenance block on the next clinic day and, if the week has no reservations yet, a reservation of the first 20
 * minutes of every other appointment of the week, on a free unit of a type that changes from one to the next. The
 * names are generic. Running it again changes nothing.
 */
@Component
@Profile("dev")
@Order(200)
class DevSeedEquipmentInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSeedEquipmentInitializer.class);

    /** The seed's units: name, code, type and whether it is in maintenance. */
    private record SeedUnit(String name, String code, EquipmentType type, boolean maintenance) {
    }

    private static final List<SeedUnit> UNITS = List.of(
            new SeedUnit("Electroestimulador TENS de cuatro canales", "TENS-01", EquipmentType.ELECTROTHERAPY, false),
            new SeedUnit("Electroestimulador TENS portátil", "TENS-02", EquipmentType.ELECTROTHERAPY, false),
            new SeedUnit("Ultrasonido terapéutico", "US-01", EquipmentType.ULTRASOUND, false),
            new SeedUnit("Láser de baja potencia", "LAS-01", EquipmentType.LASER, false),
            new SeedUnit("Equipo de magnetoterapia", "MAG-01", EquipmentType.MAGNETOTHERAPY, true),
            new SeedUnit("Compresero de calor húmedo", "TER-01", EquipmentType.THERMOTHERAPY, false),
            new SeedUnit("Equipo de crioterapia", "CRI-01", EquipmentType.CRYOTHERAPY, false),
            new SeedUnit("Camilla de tracción", "TRA-01", EquipmentType.TRACTION, false),
            new SeedUnit("Percutor de alta intensidad", "PERC-01", EquipmentType.PERCUSSION, false),
            new SeedUnit("Masajeador eléctrico", "MASJ-01", EquipmentType.MASSAGER, false),
            new SeedUnit("Equipo de realidad virtual", "RV-01", EquipmentType.VIRTUAL_REALITY, false),
            new SeedUnit("Jaula de Rocher", "ROCH-01", EquipmentType.ROCHER_CAGE, false),
            new SeedUnit("Caminadora", "CAM-01", EquipmentType.TREADMILL, false),
            new SeedUnit("Bicicleta estática", "BICI-01", EquipmentType.STATIONARY_BIKE, false));

    private static final List<EquipmentType> ROTATION = List.of(EquipmentType.ELECTROTHERAPY,
            EquipmentType.ULTRASOUND, EquipmentType.THERMOTHERAPY, EquipmentType.LASER, EquipmentType.CRYOTHERAPY);

    private static final int RESERVED_MINUTES = 20;

    private final EquipmentUnitRepository unitRepository;
    private final MaintenanceBlockRepository blockRepository;
    private final EquipmentReservationRepository reservationRepository;
    private final AppointmentQueries appointmentQueries;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    DevSeedEquipmentInitializer(EquipmentUnitRepository unitRepository, MaintenanceBlockRepository blockRepository,
            EquipmentReservationRepository reservationRepository, AppointmentQueries appointmentQueries,
            TransactionTemplate transactionTemplate, Clock clock) {
        this.unitRepository = unitRepository;
        this.blockRepository = blockRepository;
        this.reservationRepository = reservationRepository;
        this.appointmentQueries = appointmentQueries;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        transactionTemplate.executeWithoutResult(status -> seed());
    }

    private void seed() {
        Instant now = Instant.now(clock);
        int units = 0;
        for (SeedUnit seed : UNITS) {
            if (unitRepository.existsByCode(seed.code())) {
                continue;
            }
            EquipmentUnit unit = EquipmentUnit.create(new EquipmentUnitData(seed.name(), seed.code(), seed.type()),
                    null, now);
            if (seed.maintenance()) {
                unit.changeStatus(EquipmentUnitStatus.MAINTENANCE, null, now);
            }
            unitRepository.save(unit);
            units++;
        }
        List<EquipmentUnit> all = unitRepository.findAllOrdered();
        LocalDate today = ClinicCalendar.today(clock);
        int blocks = 0;
        EquipmentUnit laser = all.stream().filter(unit -> unit.getCode().equals("LAS-01")).findFirst().orElse(null);
        if (laser != null && blockRepository.findPlannedFrom(today).isEmpty()) {
            blockRepository.save(MaintenanceBlock.plan(laser.getId(), nextClinicDay(today), LocalTime.of(13, 0),
                    LocalTime.of(15, 0), "Calibración preventiva", null, now));
            blocks++;
        }
        LocalDate monday = today.getDayOfWeek() == DayOfWeek.SUNDAY ? today.plusDays(1)
                : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate saturday = monday.plusDays(5);
        int reservations = 0;
        if (!reservationRepository.existsByReservationDateBetween(monday, saturday)) {
            reservations = reserve(all, appointmentQueries.busyBetween(monday, saturday), now);
        }
        log.info("Dev seed equipment units={} blocks={} reservations={}", units, blocks, reservations);
    }

    private int reserve(List<EquipmentUnit> units, List<BookedAppointment> appointments, Instant now) {
        List<EquipmentReservation> created = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < appointments.size(); i += 2) {
            BookedAppointment appointment = appointments.get(i);
            LocalTime start = appointment.start();
            LocalTime end = start.plusMinutes(RESERVED_MINUTES);
            EquipmentType type = ROTATION.get(next++ % ROTATION.size());
            units.stream()
                    .filter(unit -> unit.getType() == type && unit.isAvailable())
                    .filter(unit -> created.stream().noneMatch(other -> other.getUnitId().equals(unit.getId())
                            && other.overlaps(appointment.date(), start, end)))
                    .filter(unit -> !blockRepository.existsPlannedOverlap(unit.getId(), appointment.date(), start,
                            end))
                    .findFirst()
                    .ifPresent(unit -> created.add(EquipmentReservation.reserve(unit.getId(), appointment.id(),
                            appointment.staffRecordId(), appointment.date(), start, end, false, null, now)));
        }
        reservationRepository.saveAll(created);
        return created.size();
    }

    private static LocalDate nextClinicDay(LocalDate today) {
        LocalDate day = today.plusDays(1);
        return day.getDayOfWeek() == DayOfWeek.SUNDAY ? day.plusDays(1) : day;
    }

}
