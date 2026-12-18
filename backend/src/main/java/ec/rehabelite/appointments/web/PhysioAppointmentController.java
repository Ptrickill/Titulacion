package ec.rehabelite.appointments.web;

import ec.rehabelite.appointments.application.AppointmentService;
import ec.rehabelite.appointments.web.AppointmentResponses.PhysioAgendaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** "Mi agenda" (MEJ-07): the physiotherapist reads its own appointments, identified by the token. */
@RestController
@RequestMapping(path = "/api/physio/appointments", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Agenda", description = "Citas de los pacientes con los fisioterapeutas (MEJ-07). Sin datos clínicos.")
class PhysioAppointmentController {

    private final AppointmentService appointmentService;

    @GetMapping
    @Operation(summary = "Consultar mi agenda",
            description = "Citas agendadas, atendidas y no asistidas de la semana del fisioterapeuta autenticado, en "
                    + "orden cronológico, con si el paciente ya tiene historial clínico, si se puede registrar su "
                    + "asistencia y, desde MEJ-10, la sesión registrada desde la cita o si se puede registrar. La "
                    + "cuenta sale del token; no recibe ids. No se audita.")
    @ApiResponse(responseCode = "200", description = "Agenda de la semana")
    @ApiResponse(responseCode = "400", description = "La semana no empieza un lunes", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un registro del personal", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    PhysioAgendaResponse ownAgenda(
            @Parameter(description = "Lunes de la semana (yyyy-MM-dd); sin él, la semana actual de la clínica")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return PhysioAgendaResponse.of(appointmentService.physioAgenda(weekStart));
    }

}
