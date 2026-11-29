package ec.rehabelite.appointments.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.application.AppointmentService.AppointmentCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;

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

    @Schema(description = "Nuevo estado: CANCELLED (recepción), ATTENDED o NO_SHOW (fisioterapeuta de la cita)")
    record ChangeAppointmentStatusRequest(@Schema(example = "CANCELLED") @NotNull AppointmentStatus status) {
    }

}
