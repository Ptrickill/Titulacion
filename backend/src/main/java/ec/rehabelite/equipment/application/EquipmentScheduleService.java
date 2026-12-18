package ec.rehabelite.equipment.application;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toMap;

import ec.rehabelite.appointments.AppointmentQueries;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentReservationRepository;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.domain.MaintenanceBlockRepository;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.PhysiotherapistSchedules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The equipment's calendar and usage (MEJ-12). The occupancy (D78) is read by the reception, the physiotherapists and
 * the director: each unit with its reservations (hour and the physiotherapist's name, never the patient) and its
 * maintenance. The usage (D77), for the director, adds the hours of the active reservations of attended appointments
 * and compares them with the clinic's hours from Monday to Saturday. Neither is audited: no clinical data.
 */
@Service
@RequiredArgsConstructor
public class EquipmentScheduleService {

    static final int MAX_USAGE_DAYS = 366;

    private final EquipmentUnitRepository unitRepository;
    private final MaintenanceBlockRepository blockRepository;
    private final EquipmentReservationRepository reservationRepository;
    private final PhysiotherapistSchedules schedules;
    private final AppointmentQueries appointmentQueries;
    private final AppProperties properties;
    private final Clock clock;

    /** The period of the calendar: one day or a clinic week (Monday to Saturday). */
    public enum OccupancyView {
        DAY,
        WEEK
    }

    /** A reservation of the calendar: its unit, day and hours and the physiotherapist's name. */
    public record OccupiedSlot(EquipmentReservation reservation, String physiotherapistName) {
    }

    /** The calendar of the period: every unit, the reservations, the maintenance and the clinic's hours. */
    public record Occupancy(LocalDate from, LocalDate to, LocalTime openingTime, LocalTime closingTime,
            List<EquipmentUnit> units, List<OccupiedSlot> reservations, List<MaintenanceBlock> blocks) {
    }

    /**
     * The usage of a unit in the period: the minutes reserved in attended appointments and how many reservations,
     * against the minutes the clinic was open (Monday to Saturday).
     *
     * @param occupancyPercent used over available minutes, with one decimal ({@code HALF_UP})
     */
    public record UnitUsage(EquipmentUnit unit, long usedMinutes, long reservations, long availableMinutes,
            BigDecimal occupancyPercent) {
    }

    /** The usage of every unit in the period, from the most used. */
    public record Usage(LocalDate from, LocalDate to, long clinicDays, List<UnitUsage> units) {
    }

    /**
     * The occupancy of a day or of its clinic week (today by default; a Sunday shows the next week). Four statements:
     * units, reservations, maintenance and, with reservations, the physiotherapists' names.
     */
    @Transactional(readOnly = true)
    public Occupancy occupancy(LocalDate date, OccupancyView view) {
        LocalDate day = date == null ? ClinicCalendar.today(clock) : date;
        LocalDate from = day;
        LocalDate to = day;
        if (view == OccupancyView.WEEK) {
            from = day.getDayOfWeek() == DayOfWeek.SUNDAY ? day.plusDays(1)
                    : day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            to = from.plusDays(5);
        }
        List<EquipmentReservation> reservations = reservationRepository.findActiveBetween(from, to);
        Map<Long, String> names = reservations.isEmpty() ? Map.of() : schedules.all().stream()
                .collect(toMap(PhysiotherapistSchedule::staffId, PhysiotherapistSchedule::fullName));
        return new Occupancy(from, to, properties.clinic().openingTime(), properties.clinic().closingTime(),
                unitRepository.findAllOrdered(),
                reservations.stream()
                        .map(reservation -> new OccupiedSlot(reservation, names.get(reservation.getStaffRecordId())))
                        .toList(),
                blockRepository.findPlannedBetween(from, to));
    }

    /**
     * The usage of the equipment in the period (from the first day of the month to today by default), from the most
     * used unit. Three statements: units, reservations and the attended appointments among theirs.
     *
     * @throws InvalidRequestException if {@code from} is after {@code to} or the period is longer than 366 days
     */
    @Transactional(readOnly = true)
    public Usage usage(LocalDate from, LocalDate to) {
        LocalDate today = ClinicCalendar.today(clock);
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw new InvalidRequestException("La fecha inicial no puede ser posterior a la fecha final.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_USAGE_DAYS) {
            throw new InvalidRequestException("El periodo admite como máximo " + MAX_USAGE_DAYS + " días.");
        }
        long clinicDays = start.datesUntil(end.plusDays(1))
                .filter(day -> day.getDayOfWeek() != DayOfWeek.SUNDAY)
                .count();
        long dailyMinutes = Duration.between(properties.clinic().openingTime(), properties.clinic().closingTime())
                .toMinutes();
        long availableMinutes = clinicDays * dailyMinutes;
        List<EquipmentReservation> reservations = reservationRepository.findActiveBetween(start, end);
        Set<Long> attended = appointmentQueries.attendedAmong(reservations.stream()
                .map(EquipmentReservation::getAppointmentId).distinct().toList());
        Map<Long, List<EquipmentReservation>> used = reservations.stream()
                .filter(reservation -> attended.contains(reservation.getAppointmentId()))
                .collect(groupingBy(EquipmentReservation::getUnitId));
        List<UnitUsage> units = unitRepository.findAllOrdered().stream()
                .map(unit -> {
                    List<EquipmentReservation> ofUnit = used.getOrDefault(unit.getId(), List.of());
                    long minutes = ofUnit.stream()
                            .mapToLong(r -> Duration.between(r.getStartTime(), r.getEndTime()).toMinutes())
                            .sum();
                    BigDecimal percent = availableMinutes == 0 ? BigDecimal.ZERO.setScale(1)
                            : BigDecimal.valueOf(minutes * 100L)
                                    .divide(BigDecimal.valueOf(availableMinutes), 1, RoundingMode.HALF_UP);
                    return new UnitUsage(unit, minutes, ofUnit.size(), availableMinutes, percent);
                })
                .sorted((a, b) -> Long.compare(b.usedMinutes(), a.usedMinutes()))
                .toList();
        return new Usage(start, end, clinicDays, units);
    }

}
