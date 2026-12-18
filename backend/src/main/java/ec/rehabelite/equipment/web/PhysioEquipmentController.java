package ec.rehabelite.equipment.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.equipment.application.EquipmentReservationService;
import ec.rehabelite.equipment.application.EquipmentReservationService.ReserveCommand;
import ec.rehabelite.equipment.application.EquipmentReservationService.WeekReservations;
import ec.rehabelite.equipment.web.EquipmentDtos.OptionsResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.ReservationResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.UnitSummaryResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.WeekReservationsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The physiotherapist's equipment reservations (MEJ-12): for a window of an own appointment, with the warning of the
 * patient's contraindications (it never blocks), and their release.
 */
@RestController
@RequestMapping(path = "/api/physio", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Reservas de equipos", description = "Reservas de equipos del fisioterapeuta en sus citas (MEJ-12).")
class PhysioEquipmentController {

    private final EquipmentReservationService reservationService;

    record ReserveRequest(@NotNull Long unitId,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") @NotNull LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:20") @NotNull LocalTime end,
            @Schema(description = "El fisioterapeuta revisó las contraindicaciones del paciente que afectan al equipo "
                    + "y decide usarlo") Boolean contraindicationsConfirmed) {
    }

    @GetMapping("/equipment-units")
    @Operation(summary = "Listar los equipos", description = "Los equipos con su tipo y estado, para elegir el de una "
            + "intervención de la sesión. No se audita.")
    List<UnitSummaryResponse> units() {
        return reservationService.catalog().stream().map(UnitSummaryResponse::of).toList();
    }

    @GetMapping("/equipment-reservations")
    @Operation(summary = "Consultar mis reservas de la semana",
            description = "Las reservas activas y las liberadas por el sistema (mantenimiento, equipo no disponible o "
                    + "reprogramación) de las citas del fisioterapeuta autenticado. No se audita.")
    @ApiResponse(responseCode = "400", description = "La semana no empieza un lunes", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un registro del personal", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    WeekReservationsResponse week(
            @Parameter(description = "Lunes de la semana (yyyy-MM-dd); sin él, la semana actual de la clínica")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        WeekReservations week = reservationService.week(weekStart);
        return new WeekReservationsResponse(week.weekStart(), week.weekEnd(),
                week.reservations().stream().map(ReservationResponse::of).toList());
    }

    @GetMapping("/appointments/{appointmentId}/equipment-options")
    @Operation(summary = "Consultar las opciones de reserva de una cita",
            description = "Para la ventana elegida (sin ella, la cita entera): los tipos de equipo del plan, las "
                    + "contraindicaciones del paciente y las que afectan a cada tipo, cada equipo con su "
                    + "disponibilidad y las reservas de la cita. Solo citas propias. Audita READ ClinicalRecord si el "
                    + "paciente tiene historial.")
    @ApiResponse(responseCode = "403", description = "La cita es de otro fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cita no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    OptionsResponse options(@PathVariable Long appointmentId,
            @Parameter(description = "Inicio de la ventana (HH:mm)")
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime start,
            @Parameter(description = "Fin de la ventana (HH:mm)")
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime end) {
        return OptionsResponse.of(reservationService.options(appointmentId, start, end));
    }

    @GetMapping("/appointments/{appointmentId}/equipment-reservations")
    @Operation(summary = "Listar las reservas de una cita", description = "Las reservas activas de una cita propia. "
            + "No se audita.")
    List<ReservationResponse> ofAppointment(@PathVariable Long appointmentId) {
        return reservationService.ofAppointment(appointmentId).stream().map(ReservationResponse::of).toList();
    }

    @PostMapping("/appointments/{appointmentId}/equipment-reservations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reservar un equipo",
            description = "Un equipo disponible para una ventana dentro de una cita propia agendada que aún no "
                    + "termina. Si el paciente tiene contraindicaciones que afectan al tipo y no se confirman, 422 con "
                    + "contraindications; confirmarlas audita además CREATE ContraindicationOverride. Audita CREATE "
                    + "EquipmentReservation.")
    @ApiResponse(responseCode = "201", description = "Reserva")
    @ApiResponse(responseCode = "403", description = "La cita es de otro fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "El equipo está reservado o en mantenimiento en esa ventana",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Cita no reservable, equipo no disponible o contraindicaciones "
            + "sin confirmar", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ReservationResponse reserve(@PathVariable Long appointmentId, @Valid @RequestBody ReserveRequest request) {
        return ReservationResponse.of(reservationService.reserve(appointmentId, new ReserveCommand(
                request.unitId(), request.start(), request.end(),
                Boolean.TRUE.equals(request.contraindicationsConfirmed()))));
    }

    @PostMapping("/equipment-reservations/{reservationId}/release")
    @Operation(summary = "Liberar una reserva",
            description = "Solo una reserva activa propia que aún no termina. Audita STATUS_CHANGE "
                    + "EquipmentReservation.")
    @ApiResponse(responseCode = "403", description = "La reserva es de otro fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Ya liberada o terminada", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ReservationResponse release(@PathVariable Long reservationId) {
        return ReservationResponse.of(reservationService.release(reservationId));
    }

}
