package ec.rehabelite.appointments.domain;

import ec.rehabelite.shared.domain.InvalidRequestException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.stream.Stream;

/** A week of the clinic (MEJ-07): Monday to Saturday; the clinic does not work on Sunday. */
public record ClinicWeek(LocalDate start) {

    static final String NOT_A_MONDAY = "La semana debe empezar un lunes.";

    public ClinicWeek {
        if (start.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new InvalidRequestException(NOT_A_MONDAY);
        }
    }

    /** The week of the day; on Sunday, the next one, the first the clinic still works. */
    public static ClinicWeek of(LocalDate day) {
        if (day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return new ClinicWeek(day.plusDays(1));
        }
        return new ClinicWeek(day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
    }

    /** The given Monday, or the week of today without one. */
    public static ClinicWeek startingOn(LocalDate monday, LocalDate today) {
        return monday == null ? of(today) : new ClinicWeek(monday);
    }

    /** Saturday. */
    public LocalDate end() {
        return start.plusDays(5);
    }

    public List<LocalDate> days() {
        return Stream.iterate(start, day -> day.plusDays(1)).limit(6).toList();
    }

}
