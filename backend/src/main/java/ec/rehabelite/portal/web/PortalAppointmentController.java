package ec.rehabelite.portal.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.UpcomingAppointment;
import ec.rehabelite.portal.application.PortalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Mis próximas citas" (MEJ-07), read only. The patient is the one linked to the authenticated account: the endpoint
 * receives no patient id.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Portal del paciente", description = "Consultas de solo lectura del propio paciente")
class PortalAppointmentController {

    private final PortalService portalService;

    @Schema(description = "Próxima cita del paciente")
    record PortalAppointmentResponse(
            @Schema(example = "2026-12-01") LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:45") LocalTime end,
            AppointmentType type,
            String physiotherapistName) {

        static PortalAppointmentResponse of(UpcomingAppointment appointment) {
            return new PortalAppointmentResponse(appointment.date(), appointment.start(), appointment.end(),
                    appointment.type(), appointment.physiotherapistName());
        }

    }

    @GetMapping(path = "/api/portal/appointments", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Mis próximas citas",
            description = "Citas agendadas del paciente de la cuenta que aún no terminan, de la más cercana a la más "
                    + "lejana: día, hora, tipo y fisioterapeuta. Sin citas responde []. No se audita.")
    @ApiResponse(responseCode = "200", description = "Próximas citas")
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un paciente vinculado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    List<PortalAppointmentResponse> upcoming() {
        return portalService.upcomingAppointments().stream().map(PortalAppointmentResponse::of).toList();
    }

}
