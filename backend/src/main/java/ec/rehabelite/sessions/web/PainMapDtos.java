package ec.rehabelite.sessions.web;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.PainZone.PainDepth;
import ec.rehabelite.clinicalrecords.PainZone.PainPattern;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** Request and response bodies of the pain map of the sessions and of the body chart (MEJ-09). */
final class PainMapDtos {

    private PainMapDtos() {
    }

    @Schema(description = "Zona con dolor del mapa corporal")
    record PainZoneRequest(
            @Schema(description = "Código de la zona", example = "LUMBAR_SPINE") @NotNull BodyZone zone,
            @Schema(description = "Intensidad (EVA), de 0 a 10", example = "5") @NotNull @Min(0) @Max(10)
            Integer intensity,
            @Schema(description = "Tipos de dolor") @Size(max = 6) List<PainType> types,
            @Schema(description = "Constante o intermitente") PainPattern pattern,
            @Schema(description = "Superficial o profundo") PainDepth depth,
            @Schema(description = "Zona hacia la que irradia") BodyZone radiatesTo) {

        PainZone toZone() {
            return new PainZone(zone, intensity, types, pattern, depth, radiatesTo);
        }

        static List<PainZone> toZones(List<PainZoneRequest> zones) {
            return zones == null ? null : PainZone.normalize(zones.stream().map(PainZoneRequest::toZone).toList());
        }
    }

    @Schema(description = "Zona con dolor del mapa corporal")
    record PainZoneResponse(String zone, int intensity, List<String> types, @Schema(nullable = true) String pattern,
            @Schema(nullable = true) String depth, @Schema(nullable = true) String radiatesTo) {

        static PainZoneResponse of(PainZone zone) {
            return new PainZoneResponse(zone.zone().name(), zone.intensity(),
                    zone.types().stream().map(Enum::name).toList(), name(zone.pattern()), name(zone.depth()),
                    name(zone.radiatesTo()));
        }

        /** Null stays null: a session without a recorded map. */
        static List<PainZoneResponse> of(List<PainZone> zones) {
            return zones == null ? null : zones.stream().map(PainZoneResponse::of).toList();
        }

        private static String name(Enum<?> value) {
            return value == null ? null : value.name();
        }
    }

    @Schema(description = "Un mapa del dolor de la evolución: la valoración inicial o una sesión")
    record PainMapPointResponse(
            @Schema(example = "Sesión 3", description = "\"Evaluación inicial\" o \"Sesión N\"") String label,
            LocalDate date,
            @Schema(description = "Sesión del mapa; null en la evaluación inicial") Long sessionId,
            @Schema(description = "Correlativo de la sesión; null en la evaluación inicial") Integer sequenceNumber,
            @Schema(description = "Zonas con dolor; vacía si no hay dolor") List<PainZoneResponse> zones) {
    }

    @Schema(description = "Mapa corporal del dolor del tratamiento y su evolución")
    record BodyChartResponse(
            Long treatmentId,
            Long patientId,
            @Schema(description = "Si el tratamiento está activo") boolean active,
            @Schema(description = "El mapa de la valoración inicial, si se registró, seguido del de cada sesión que lo "
                    + "registró, en orden cronológico")
            List<PainMapPointResponse> points) {
    }

}
