package ec.rehabelite.equipment.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.equipment.application.EquipmentCatalogService;
import ec.rehabelite.equipment.application.EquipmentCatalogService.BlockCommand;
import ec.rehabelite.equipment.application.EquipmentCatalogService.ChangeResult;
import ec.rehabelite.equipment.application.EquipmentCatalogService.UnitView;
import ec.rehabelite.equipment.application.EquipmentScheduleService;
import ec.rehabelite.equipment.application.EquipmentScheduleService.OccupancyView;
import ec.rehabelite.equipment.domain.EquipmentUnitData;
import ec.rehabelite.equipment.domain.EquipmentUnitStatus;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.web.EquipmentDtos.BlockChangeResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.BlockResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.OccupancyResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.UnitChangeResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.UnitResponse;
import ec.rehabelite.equipment.web.EquipmentDtos.UsageResponse;
import ec.rehabelite.shared.domain.EquipmentType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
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
 * The equipment of the operations director (MEJ-12): the catalog, the status and the maintenance of each unit, the
 * occupancy calendar (also of the reception and the physiotherapists) and the usage. Never a patient.
 */
@RestController
@RequestMapping(path = "/api/equipment", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Equipos", description = "Catálogo, mantenimiento, ocupación y uso de los equipos (MEJ-12). Sin datos "
        + "del paciente.")
class EquipmentController {

    private final EquipmentCatalogService catalogService;
    private final EquipmentScheduleService scheduleService;

    record UnitRequest(
            @Schema(example = "Ultrasonido terapéutico") @NotNull @Size(max = 80) String name,
            @Schema(example = "US-02") @NotNull @Size(max = 20) String code,
            @NotNull EquipmentType type) {

        EquipmentUnitData toData() {
            return new EquipmentUnitData(name, code, type);
        }
    }

    record StatusRequest(@NotNull EquipmentUnitStatus status,
            @Schema(description = "Confirma liberar las reservas activas que aún no terminan")
            Boolean releaseReservations) {
    }

    record BlockRequest(@NotNull LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "13:00") @NotNull LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "15:00") @NotNull LocalTime end,
            @Schema(example = "Calibración preventiva") @NotNull @Size(max = 150) String reason,
            @Schema(description = "Confirma liberar las reservas que se cruzan") Boolean releaseReservations) {

        BlockCommand toCommand() {
            return new BlockCommand(date, start, end, reason, Boolean.TRUE.equals(releaseReservations));
        }
    }

    @GetMapping("/units")
    @Operation(summary = "Listar los equipos",
            description = "Todos los equipos por tipo y código, con su estado, sus reservas activas que aún no "
                    + "terminan y sus mantenimientos programados. No se audita.")
    List<UnitResponse> units() {
        return catalogService.units().stream().map(UnitResponse::of).toList();
    }

    @PostMapping("/units")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Registrar un equipo", description = "Nombre, código único y tipo. Audita CREATE "
            + "EquipmentUnit.")
    @ApiResponse(responseCode = "201", description = "Equipo registrado")
    @ApiResponse(responseCode = "400", description = "Datos no válidos", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Ya existe un equipo con ese código", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    UnitResponse create(@Valid @RequestBody UnitRequest request) {
        return UnitResponse.of(catalogService.create(request.toData()));
    }

    @PutMapping("/units/{id}")
    @Operation(summary = "Editar un equipo",
            description = "Nombre, código y tipo. El tipo no cambia si el equipo tiene reservas que aún no terminan "
                    + "(422). Un cambio real audita UPDATE EquipmentUnit.")
    @ApiResponse(responseCode = "200", description = "Equipo")
    @ApiResponse(responseCode = "404", description = "El equipo no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Ya existe un equipo con ese código", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Cambio de tipo con reservas", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    UnitResponse update(@PathVariable Long id, @Valid @RequestBody UnitRequest request) {
        return UnitResponse.of(catalogService.update(id, request.toData()));
    }

    @PatchMapping("/units/{id}/status")
    @Operation(summary = "Cambiar el estado de un equipo",
            description = "Disponible, en mantenimiento o fuera de servicio. Sacar de servicio un equipo con reservas "
                    + "que aún no terminan responde 422 con affectedReservations, salvo con releaseReservations: "
                    + "entonces las libera (STATUS_CHANGE EquipmentReservation). Audita STATUS_CHANGE EquipmentUnit.")
    @ApiResponse(responseCode = "200", description = "Equipo y reservas liberadas")
    @ApiResponse(responseCode = "422", description = "Reservas por liberar", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    UnitChangeResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        ChangeResult<UnitView> result = catalogService.changeStatus(id, request.status(),
                Boolean.TRUE.equals(request.releaseReservations()));
        return new UnitChangeResponse(UnitResponse.of(result.value()), result.releasedReservations());
    }

    @PostMapping("/units/{id}/maintenance-blocks")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Programar un mantenimiento",
            description = "Un día de lunes a sábado, hoy o después, dentro de la jornada. Con reservas que se cruzan "
                    + "responde 422 con affectedReservations, salvo con releaseReservations. Audita CREATE "
                    + "EquipmentMaintenanceBlock.")
    @ApiResponse(responseCode = "201", description = "Mantenimiento y reservas liberadas")
    @ApiResponse(responseCode = "400", description = "Fecha u horas no válidas", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Se cruza con otro mantenimiento o con reservas", content =
            @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    BlockChangeResponse planMaintenance(@PathVariable Long id, @Valid @RequestBody BlockRequest request) {
        ChangeResult<MaintenanceBlock> result = catalogService.planMaintenance(id, request.toCommand());
        return new BlockChangeResponse(BlockResponse.of(result.value()), result.releasedReservations());
    }

    @PostMapping("/maintenance-blocks/{id}/cancellation")
    @Operation(summary = "Cancelar un mantenimiento",
            description = "Solo uno que aún no termina. Las reservas liberadas no vuelven. Audita STATUS_CHANGE "
                    + "EquipmentMaintenanceBlock.")
    @ApiResponse(responseCode = "200", description = "Mantenimiento cancelado")
    @ApiResponse(responseCode = "422", description = "Ya cancelado o terminado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    BlockResponse cancelMaintenance(@PathVariable Long id) {
        return BlockResponse.of(catalogService.cancelMaintenance(id));
    }

    @GetMapping("/occupancy")
    @Operation(summary = "Consultar la ocupación de los equipos",
            description = "El calendario de un día o de su semana (lunes a sábado): cada equipo, sus reservas con la "
                    + "hora y el nombre del fisioterapeuta y sus mantenimientos. Nunca el paciente. Dirección, "
                    + "recepción y fisioterapeutas. No se audita.")
    OccupancyResponse occupancy(
            @Parameter(description = "Día (yyyy-MM-dd); sin él, hoy")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "DAY o WEEK; sin él, DAY")
            @RequestParam(defaultValue = "DAY") OccupancyView view) {
        return OccupancyResponse.of(scheduleService.occupancy(date, view));
    }

    @GetMapping("/usage")
    @Operation(summary = "Consultar el uso de los equipos",
            description = "Por equipo, los minutos de sus reservas activas en citas atendidas del periodo frente a los "
                    + "de la jornada de lunes a sábado, del más usado al menos usado. Sin fechas, del primer día del "
                    + "mes a hoy; hasta 366 días. No se audita.")
    @ApiResponse(responseCode = "400", description = "Rango invertido o mayor a 366 días", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    UsageResponse usage(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return UsageResponse.of(scheduleService.usage(from, to));
    }

}
