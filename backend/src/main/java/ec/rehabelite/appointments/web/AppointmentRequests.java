package ec.rehabelite.appointments.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.application.AppointmentService.AppointmentCommand;
import ec.rehabelite.appointments.application.AppointmentService.SeriesCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Request bodies of the agenda (MEJ-07). The end of the appointment is the start plus the configured duration. */
final class AppointmentRequests {

    private AppointmentRequests() {
    }

    @Schema(description = "Cita nueva")
    record BookAppointmentRequest(
            @NotNull Long patientId,
            @Schema(description = "Registro del personal del fisioterapeuta") @NotNull Long staffId,
            @Schema(example = "2026-12-01") @NotNull LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") @NotNull LocalTime start,
            @Schema(example = "INITIAL_ASSESSMENT") @NotNull AppointmentType type) {

        AppointmentCommand toCommand() {
            return new AppointmentCommand(patientId, staffId, date, start, type);
        }

    }

    @Schema(description = "Nuevo día, hora, fisioterapeuta o tipo de una cita agendada")
    record RescheduleAppointmentRequest(
            @Schema(description = "Registro del personal del fisioterapeuta") @NotNull Long staffId,
            @Schema(example = "2026-12-02") @NotNull LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:30") @NotNull LocalTime start,
            @Schema(example = "FOLLOW_UP") @NotNull AppointmentType type) {

        AppointmentCommand toCommand() {
            return new AppointmentCommand(null, staffId, date, start, type);
        }

    }

    @Schema(description = "MEJ-13: serie de citas de seguimiento con un fisioterapeuta, los mismos días de la semana a "
            + "la misma hora")
    record BookSeriesRequest(
            @NotNull Long patientId,
            @Schema(description = "Registro del personal del fisioterapeuta") @NotNull Long staffId,
            @Schema(description = "Días de la semana, de 1 (lunes) a 6 (sábado)", example = "[1, 3, 5]")
            @NotEmpty @Size(max = 6) List<@NotNull @Min(1) @Max(6) Integer> days,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") @NotNull LocalTime start,
            @Schema(description = "Número de citas, de 1 a 30", example = "10") @NotNull @Min(1) @Max(30) Integer count,
            @Schema(description = "Primer día de la serie; sin él, hoy", example = "2026-12-07", nullable = true)
            LocalDate from) {

        SeriesCommand toCommand() {
            Set<DayOfWeek> weekDays = EnumSet.noneOf(DayOfWeek.class);
            days.forEach(day -> weekDays.add(DayOfWeek.of(day)));
            return new SeriesCommand(patientId, staffId, weekDays, start, count, from);
        }

    }

    @Schema(description = "Nuevo estado: CANCELLED (recepción), ATTENDED o NO_SHOW (fisioterapeuta de la cita)")
    record ChangeAppointmentStatusRequest(@Schema(example = "CANCELLED") @NotNull AppointmentStatus status) {
    }

}
