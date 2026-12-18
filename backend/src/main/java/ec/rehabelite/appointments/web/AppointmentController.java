package ec.rehabelite.appointments.web;

import ec.rehabelite.appointments.application.AppointmentService;
import ec.rehabelite.appointments.application.AppointmentService.RescheduledView;
import ec.rehabelite.appointments.application.SystemCancellationService;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.web.AppointmentRequests.BookAppointmentRequest;
import ec.rehabelite.appointments.web.AppointmentRequests.BookSeriesRequest;
import ec.rehabelite.appointments.web.AppointmentRequests.ChangeAppointmentStatusRequest;
import ec.rehabelite.appointments.web.AppointmentRequests.RescheduleAppointmentRequest;
import ec.rehabelite.appointments.web.AppointmentResponses.AgendaResponse;
import ec.rehabelite.appointments.web.AppointmentResponses.AppointmentResponse;
import ec.rehabelite.appointments.web.AppointmentResponses.CancellationPreviewResponse;
import ec.rehabelite.appointments.web.AppointmentResponses.SeriesResponse;
import ec.rehabelite.appointments.web.AppointmentResponses.SuggestedSpecialistResponse;
import ec.rehabelite.appointments.web.AppointmentResponses.UpcomingFreeSlotsResponse;
import ec.rehabelite.shared.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The reception's agenda (MEJ-07): the week, bookings, rescheduling and status changes. The status change is shared
 * with the physiotherapist, who records the attendance of its own appointments.
 */
@RestController
@RequestMapping(path = "/api/appointments", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Agenda", description = "Citas de los pacientes con los fisioterapeutas (MEJ-07). Sin datos clínicos.")
class AppointmentController {

    private final AppointmentService appointmentService;
    private final SystemCancellationService systemCancellationService;
    private final AppProperties properties;

    @GetMapping("/agenda")
    @Operation(summary = "Agenda semanal",
            description = "De lunes a sábado: los fisioterapeutas activos (todos o el elegido) con su horario, las "
                    + "citas agendadas, atendidas y no asistidas de la semana, y los espacios libres (desde el inicio "
                    + "de cada franja, cada duración de cita, sin cruces y desde la hora actual de Quito). Con "
                    + "includeSystemCancelled, también las citas canceladas por el sistema (TEC-17). Solo "
                    + "recepción. No se audita.")
    @ApiResponse(responseCode = "200", description = "Agenda de la semana")
    @ApiResponse(responseCode = "400", description = "La semana no empieza un lunes o la fecha está mal escrita",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El fisioterapeuta no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    AgendaResponse agenda(
            @Parameter(description = "Lunes de la semana (yyyy-MM-dd); sin él, la semana actual de la clínica")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart,
            @Parameter(description = "Registro del personal del fisioterapeuta; sin él, todos")
            @RequestParam(required = false) Long staffId,
            @Parameter(description = "Agregar las citas de la semana canceladas por el sistema (TEC-17)")
            @RequestParam(defaultValue = "false") boolean includeSystemCancelled) {
        return AgendaResponse.of(appointmentService.agenda(weekStart, staffId, includeSystemCancelled),
                properties.clinic());
    }

    @GetMapping("/cancellation-preview")
    @Operation(summary = "Citas que cancelaría el sistema",
            description = "TEC-17: cuántas citas agendadas que aún no empiezan se cancelarán al desactivar la cuenta "
                    + "de un fisioterapeuta (staffId, solo la dirección operativa), o al revocar el consentimiento "
                    + "del tratamiento de datos o aceptar la eliminación de un paciente (patientId). Solo un número: "
                    + "no se audita.")
    @ApiResponse(responseCode = "200", description = "Número de citas")
    @ApiResponse(responseCode = "400", description = "Falta el fisioterapeuta o el paciente, o vienen ambos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "La recepción consulta un fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    CancellationPreviewResponse cancellationPreview(
            @Parameter(description = "Registro del personal del fisioterapeuta")
            @RequestParam(required = false) Long staffId,
            @Parameter(description = "Paciente") @RequestParam(required = false) Long patientId) {
        return new CancellationPreviewResponse(systemCancellationService.preview(staffId, patientId));
    }

    @GetMapping("/suggested-specialist")
    @Operation(summary = "Especialista sugerido",
            description = "MEJ-13: el fisioterapeuta que el asistente \"Agendar cita\" preselecciona: en un "
                    + "seguimiento, el responsable del tratamiento activo o en valoración del paciente; en una "
                    + "evaluación inicial, el especialista asignado. Responde 200 sin cuerpo si no hay uno activo. "
                    + "Solo el nombre: no se audita.")
    @ApiResponse(responseCode = "200", description = "Fisioterapeuta sugerido, o sin cuerpo")
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<SuggestedSpecialistResponse> suggestedSpecialist(@RequestParam Long patientId,
            @RequestParam AppointmentType type) {
        return appointmentService.suggestedSpecialist(patientId, type)
                .map(SuggestedSpecialistResponse::of)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.ok().build());
    }

    @GetMapping("/free-slots")
    @Operation(summary = "Próximos espacios libres de un fisioterapeuta",
            description = "MEJ-13: desde hoy (desde la hora actual de Quito) durante los días pedidos (14 por "
                    + "defecto), con las reglas de la agenda. Solo recepción. No se audita.")
    @ApiResponse(responseCode = "200", description = "Espacios libres por día y hora")
    @ApiResponse(responseCode = "404", description = "El fisioterapeuta no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El fisioterapeuta no está activo", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    UpcomingFreeSlotsResponse freeSlots(
            @Parameter(description = "Registro del personal del fisioterapeuta") @RequestParam Long staffId,
            @Parameter(description = "Días desde hoy, de 1 a 28") @RequestParam(defaultValue = "14") @Min(1) @Max(28)
            int days) {
        return UpcomingFreeSlotsResponse.of(appointmentService.freeSlots(staffId, days));
    }

    @PostMapping(path = "/series", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Agendar una serie de seguimientos",
            description = "MEJ-13: una cita de seguimiento por cada una pedida, los días de la semana elegidos a la "
                    + "hora indicada, desde el primer día. En una transacción se agendan las que cumplen las reglas de "
                    + "una reserva y se devuelven las que chocan con su motivo, para resolverlas a mano. Cada cita "
                    + "agendada queda auditada como CREATE Appointment.")
    @ApiResponse(responseCode = "200", description = "Citas agendadas y las que chocan")
    @ApiResponse(responseCode = "400", description = "Datos incompletos, un domingo o una serie que empieza en el "
            + "pasado", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente o el fisioterapeuta no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Sin consentimiento o bloqueado, o fisioterapeuta inactivo",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    SeriesResponse bookSeries(@Valid @RequestBody BookSeriesRequest request) {
        return SeriesResponse.of(appointmentService.bookSeries(request.toCommand()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Agendar una cita",
            description = "La cita dura app.appointments.default-duration (45 min). Debe quedar dentro de una franja "
                    + "del fisioterapeuta, no estar en el pasado y no cruzarse con otra cita del fisioterapeuta ni del "
                    + "paciente. El paciente necesita el consentimiento vigente para el tratamiento de sus datos y no "
                    + "estar bloqueado. Queda auditada como CREATE Appointment.")
    @ApiResponse(responseCode = "201", description = "Cita agendada")
    @ApiResponse(responseCode = "400", description = "Datos incompletos o mal escritos", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente o el fisioterapeuta no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Ese espacio acaba de ser tomado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Sin consentimiento o bloqueado, fisioterapeuta inactivo, en el "
            + "pasado, fuera del horario o el paciente ya tiene una cita a esa hora", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    AppointmentResponse book(@Valid @RequestBody BookAppointmentRequest request) {
        return AppointmentResponse.of(appointmentService.book(request.toCommand()));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Reprogramar una cita",
            description = "Solo una cita agendada que aún no empieza. Vuelve a comprobar todas las reglas de la "
                    + "reserva. Enviar los mismos datos no cambia ni audita nada; un cambio real queda auditado como "
                    + "UPDATE Appointment. MEJ-12: las reservas de equipos se mueven con la cita o se liberan; "
                    + "releasedEquipmentReservations dice cuántas se liberaron.")
    @ApiResponse(responseCode = "200", description = "Cita reprogramada")
    @ApiResponse(responseCode = "404", description = "La cita o el fisioterapeuta no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Ese espacio acaba de ser tomado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "La cita ya empezó o no está agendada, o falla una regla de la "
            + "reserva", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleAppointmentRequest request) {
        RescheduledView rescheduled = appointmentService.reschedule(id, request.toCommand());
        return AppointmentResponse.of(rescheduled.view(), rescheduled.releasedEquipmentReservations());
    }

    @PatchMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Cambiar el estado de una cita",
            description = "La recepción cancela una cita agendada (CANCELLED). El fisioterapeuta de la cita la marca "
                    + "como atendida (ATTENDED) o no asistida (NO_SHOW) desde su hora de inicio. Queda auditado como "
                    + "STATUS_CHANGE Appointment.")
    @ApiResponse(responseCode = "200", description = "Cita con su nuevo estado")
    @ApiResponse(responseCode = "403", description = "El usuario no puede poner ese estado en esa cita", content =
            @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cita no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Transición no permitida o la cita aún no empieza", content =
            @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    AppointmentResponse changeStatus(@PathVariable Long id,
            @Valid @RequestBody ChangeAppointmentStatusRequest request) {
        return AppointmentResponse.of(appointmentService.changeStatus(id, request.status()));
    }

}
