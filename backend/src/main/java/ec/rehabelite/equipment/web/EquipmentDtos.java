package ec.rehabelite.equipment.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.equipment.application.EquipmentCatalogService.UnitView;
import ec.rehabelite.equipment.application.EquipmentReservationService.Options;
import ec.rehabelite.equipment.application.EquipmentReservationService.ReservationView;
import ec.rehabelite.equipment.application.EquipmentReservationService.UnitOption;
import ec.rehabelite.equipment.application.EquipmentScheduleService.Occupancy;
import ec.rehabelite.equipment.application.EquipmentScheduleService.Usage;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitStatus;
import ec.rehabelite.equipment.domain.MaintenanceBlock;
import ec.rehabelite.equipment.domain.ReleaseReason;
import ec.rehabelite.equipment.domain.ReservationStatus;
import ec.rehabelite.shared.domain.EquipmentType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Requests and responses of the equipment (MEJ-12). Times are "HH:mm", local time of Quito. */
final class EquipmentDtos {

    private EquipmentDtos() {
    }

    @Schema(description = "Equipo del catálogo")
    record UnitResponse(Long id, String name, String code, EquipmentType type, String typeLabel,
            EquipmentUnitStatus status, String statusLabel,
            @Schema(description = "Reservas activas que aún no terminan") long upcomingReservations,
            @Schema(description = "Mantenimientos programados que aún no terminan") List<BlockResponse> upcomingBlocks) {

        static UnitResponse of(UnitView view) {
            EquipmentUnit unit = view.unit();
            return new UnitResponse(unit.getId(), unit.getName(), unit.getCode(), unit.getType(),
                    unit.getType().label(), unit.getStatus(), unit.getStatus().label(), view.upcomingReservations(),
                    view.upcomingBlocks().stream().map(BlockResponse::of).toList());
        }
    }

    @Schema(description = "Equipo, sin sus reservas")
    record UnitSummaryResponse(Long id, String name, String code, EquipmentType type, String typeLabel,
            EquipmentUnitStatus status, String statusLabel) {

        static UnitSummaryResponse of(EquipmentUnit unit) {
            return new UnitSummaryResponse(unit.getId(), unit.getName(), unit.getCode(), unit.getType(),
                    unit.getType().label(), unit.getStatus(), unit.getStatus().label());
        }
    }

    @Schema(description = "Mantenimiento programado de un equipo")
    record BlockResponse(Long id, Long unitId, LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "13:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "15:00") LocalTime end,
            @Schema(example = "Calibración preventiva") String reason, boolean cancelled) {

        static BlockResponse of(MaintenanceBlock block) {
            return new BlockResponse(block.getId(), block.getUnitId(), block.getBlockDate(), block.getStartTime(),
                    block.getEndTime(), block.getReason(), block.isCancelled());
        }
    }

    @Schema(description = "Resultado de un cambio que puede liberar reservas")
    record UnitChangeResponse(UnitResponse unit, int releasedReservations) {
    }

    @Schema(description = "Mantenimiento programado y reservas que liberó")
    record BlockChangeResponse(BlockResponse block, int releasedReservations) {
    }

    @Schema(description = "Reserva de un equipo para una cita")
    record ReservationResponse(Long id, Long appointmentId, Long unitId, String unitName, String unitCode,
            EquipmentType type, String typeLabel, LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:20") LocalTime end,
            ReservationStatus status,
            @Schema(nullable = true) ReleaseReason releaseReason,
            @Schema(nullable = true, example = "Mantenimiento del equipo") String releaseReasonLabel,
            @Schema(description = "El fisioterapeuta confirmó una contraindicación del paciente")
            boolean contraindicationConfirmed) {

        static ReservationResponse of(ReservationView view) {
            EquipmentReservation reservation = view.reservation();
            EquipmentUnit unit = view.unit();
            return new ReservationResponse(reservation.getId(), reservation.getAppointmentId(), unit.getId(),
                    unit.getName(), unit.getCode(), unit.getType(), unit.getType().label(),
                    reservation.getReservationDate(), reservation.getStartTime(), reservation.getEndTime(),
                    reservation.getStatus(), reservation.getReleaseReason(),
                    reservation.getReleaseReason() == null ? null : reservation.getReleaseReason().label(),
                    reservation.getContraindicationConfirmedAt() != null);
        }
    }

    record WeekReservationsResponse(LocalDate weekStart, LocalDate weekEnd, List<ReservationResponse> reservations) {
    }

    record LabeledResponse(String code, String label) {

        static LabeledResponse of(Contraindication contraindication) {
            return new LabeledResponse(contraindication.name(), contraindication.label());
        }
    }

    @Schema(description = "Contraindicaciones del paciente que afectan a un tipo de equipo (solo advierten)")
    record TypeWarningResponse(EquipmentType type, String typeLabel, List<LabeledResponse> contraindications) {
    }

    @Schema(description = "Equipo y si se puede reservar en la ventana elegida")
    record UnitOptionResponse(Long id, String name, String code, EquipmentType type, String typeLabel,
            EquipmentUnitStatus status, boolean available,
            @Schema(nullable = true, example = "Reservado de 09:00 a 09:30") String unavailableReason) {

        static UnitOptionResponse of(UnitOption option) {
            EquipmentUnit unit = option.unit();
            return new UnitOptionResponse(unit.getId(), unit.getName(), unit.getCode(), unit.getType(),
                    unit.getType().label(), unit.getStatus(), option.available(), option.unavailableReason());
        }
    }

    @Schema(description = "Opciones para reservar un equipo en una cita")
    record OptionsResponse(Long appointmentId, LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime appointmentStart,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime appointmentEnd,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime end,
            @Schema(description = "Tipos de equipo de las intervenciones del plan") List<EquipmentType> suggestedTypes,
            @Schema(description = "Contraindicaciones registradas como Sí") List<LabeledResponse> contraindications,
            List<TypeWarningResponse> warnings,
            List<UnitOptionResponse> units,
            @Schema(description = "Reservas activas de la cita") List<ReservationResponse> reservations) {

        static OptionsResponse of(Options options) {
            return new OptionsResponse(options.appointment().id(), options.appointment().date(),
                    options.appointment().start(), options.appointment().end(), options.start(), options.end(),
                    options.suggestedTypes().stream().sorted().toList(),
                    options.contraindications().stream().map(LabeledResponse::of).toList(),
                    options.warnings().entrySet().stream()
                            .map(entry -> new TypeWarningResponse(entry.getKey(), entry.getKey().label(),
                                    entry.getValue().stream().map(LabeledResponse::of).toList()))
                            .toList(),
                    options.units().stream().map(UnitOptionResponse::of).toList(),
                    options.reservations().stream().map(ReservationResponse::of).toList());
        }
    }

    @Schema(description = "Calendario de ocupación de los equipos: nunca el paciente")
    record OccupancyResponse(LocalDate from, LocalDate to,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "07:00") LocalTime openingTime,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "20:00") LocalTime closingTime,
            List<UnitSummaryResponse> units, List<OccupiedResponse> reservations, List<BlockResponse> blocks) {

        static OccupancyResponse of(Occupancy occupancy) {
            return new OccupancyResponse(occupancy.from(), occupancy.to(), occupancy.openingTime(),
                    occupancy.closingTime(), occupancy.units().stream().map(UnitSummaryResponse::of).toList(),
                    occupancy.reservations().stream()
                            .map(slot -> new OccupiedResponse(slot.reservation().getId(),
                                    slot.reservation().getUnitId(), slot.reservation().getReservationDate(),
                                    slot.reservation().getStartTime(), slot.reservation().getEndTime(),
                                    slot.physiotherapistName()))
                            .toList(),
                    occupancy.blocks().stream().map(BlockResponse::of).toList());
        }
    }

    @Schema(description = "Reserva del calendario: el equipo, la hora y el fisioterapeuta, sin el paciente")
    record OccupiedResponse(Long id, Long unitId, LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string") LocalTime end,
            String physiotherapistName) {
    }

    @Schema(description = "Uso de los equipos en el periodo")
    record UsageResponse(LocalDate from, LocalDate to,
            @Schema(description = "Días de lunes a sábado del periodo") long clinicDays,
            List<UnitUsageResponse> units) {

        static UsageResponse of(Usage usage) {
            return new UsageResponse(usage.from(), usage.to(), usage.clinicDays(), usage.units().stream()
                    .map(unit -> new UnitUsageResponse(unit.unit().getId(), unit.unit().getName(),
                            unit.unit().getCode(), unit.unit().getType(), unit.unit().getType().label(),
                            unit.unit().getStatus(), unit.usedMinutes(),
                            BigDecimal.valueOf(unit.usedMinutes()).divide(BigDecimal.valueOf(60), 1,
                                    RoundingMode.HALF_UP),
                            unit.reservations(), unit.availableMinutes(), unit.occupancyPercent()))
                    .toList());
        }
    }

    @Schema(description = "Uso de un equipo: reservas activas de citas atendidas")
    record UnitUsageResponse(Long unitId, String name, String code, EquipmentType type, String typeLabel,
            EquipmentUnitStatus status, long usedMinutes,
            @Schema(example = "12.5") BigDecimal usedHours, long reservations, long availableMinutes,
            @Schema(description = "Minutos usados sobre los de la jornada, con un decimal", example = "3.2")
            BigDecimal occupancyPercent) {
    }

}
