package ec.rehabelite.sessions.web;

import ec.rehabelite.sessions.domain.MeasurementKind;
import ec.rehabelite.sessions.domain.MeasurementSide;
import ec.rehabelite.sessions.domain.SessionComparison;
import ec.rehabelite.sessions.domain.SoapDetails;
import ec.rehabelite.sessions.domain.SoapDetails.AppliedIntervention;
import ec.rehabelite.sessions.domain.SoapDetails.HomeExercisePrescription;
import ec.rehabelite.sessions.domain.SoapDetails.Measurement;
import ec.rehabelite.sessions.domain.Tolerance;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The SOAP details of a therapy session (MEJ-10) in the requests and the responses: codes of the catalogs of
 * {@code GET /api/clinical-catalogs} (movements, muscle groups, interventions and home exercises), with their labels
 * in the responses.
 */
final class SoapDtos {

    private SoapDtos() {
    }

    @Schema(description = "Medición clave: goniometría en grados (ROM) o fuerza de Daniels de 0 a 5 (STRENGTH)")
    record MeasurementRequest(
            @NotNull MeasurementKind kind,
            @Schema(description = "Código del movimiento o del grupo muscular", example = "KNEE_FLEXION")
            @NotBlank @Size(max = 40) String code,
            @NotNull MeasurementSide side,
            @Schema(example = "110") @NotNull Integer value) {
    }

    @Schema(description = "Intervención aplicada, del catálogo del plan, y su duración")
    record InterventionRequest(
            @Schema(example = "MANUAL_THERAPY") @NotBlank @Size(max = 40) String intervention,
            @Schema(example = "15") @NotNull @Min(1) @Max(120) Integer durationMinutes,
            @Schema(nullable = true, description = "MEJ-12: equipo usado, solo en una intervención que lo necesita")
            Long equipmentUnitId,
            @Schema(nullable = true, description = "MEJ-18: material usado (no reservable), códigos del catálogo",
                    example = "[\"ELASTIC_BAND\"]")
            @Size(max = 10) List<@NotBlank @Size(max = 20) String> materials) {
    }

    @Schema(description = "Ejercicio para casa de una plantilla, con su dosis")
    record HomeExerciseRequest(
            @Schema(example = "GLUTE_BRIDGE") @NotBlank @Size(max = 40) String exercise,
            @Schema(example = "3") @NotNull @Min(1) @Max(10) Integer sets,
            @Schema(example = "10") @NotNull @Min(1) @Max(100) Integer repetitions,
            @Schema(example = "2") @NotNull @Min(1) @Max(5) Integer timesPerDay) {
    }

    static SoapDetails toSoap(SessionComparison comparedToPrevious, Tolerance tolerance,
            List<MeasurementRequest> measurements, List<InterventionRequest> interventions,
            List<HomeExerciseRequest> homeExercises) {
        return new SoapDetails(comparedToPrevious, tolerance,
                measurements == null ? List.of() : measurements.stream()
                        .map(m -> new Measurement(m.kind(), m.code(), m.side(), m.value())).toList(),
                interventions == null ? List.of() : interventions.stream()
                        .map(i -> new AppliedIntervention(i.intervention(), i.durationMinutes(),
                                i.equipmentUnitId(), i.materials()))
                        .toList(),
                homeExercises == null ? List.of() : homeExercises.stream()
                        .map(e -> new HomeExercisePrescription(e.exercise(), e.sets(), e.repetitions(),
                                e.timesPerDay()))
                        .toList());
    }

    @Schema(description = "MEJ-10: detalles SOAP de la sesión (uso interno; el portal solo ve los ejercicios y los "
            + "nombres de las intervenciones)")
    record SoapResponse(
            @Schema(nullable = true, description = "S: comparado con la sesión anterior") SessionComparison
            comparedToPrevious,
            @Schema(nullable = true, description = "A: tolerancia") Tolerance tolerance,
            List<MeasurementResponse> measurements,
            List<InterventionResponse> interventions,
            List<HomeExerciseResponse> homeExercises) {

        static SoapResponse of(SoapDetails soap, Map<Long, String> equipmentLabels) {
            return new SoapResponse(soap.comparedToPrevious(), soap.tolerance(),
                    soap.measurements().stream().map(m -> new MeasurementResponse(m.kind(), m.code(), m.label(),
                            m.side(), m.value())).toList(),
                    soap.interventions().stream().map(i -> new InterventionResponse(i.code(), i.label(),
                            i.durationMinutes(), i.equipmentUnitId(),
                            i.equipmentUnitId() == null ? null : equipmentLabels.get(i.equipmentUnitId()),
                            materials(i)))
                            .toList(),
                    soap.homeExercises().stream().map(e -> new HomeExerciseResponse(e.code(), e.label(), e.sets(),
                            e.repetitions(), e.timesPerDay(), e.dosage())).toList());
        }

        private static List<MaterialResponse> materials(AppliedIntervention intervention) {
            List<String> labels = intervention.materialLabels();
            return IntStream.range(0, labels.size())
                    .mapToObj(i -> new MaterialResponse(intervention.materials().get(i), labels.get(i))).toList();
        }
    }

    record MeasurementResponse(MeasurementKind kind, String code, String label, MeasurementSide side, int value) {
    }

    record InterventionResponse(String code, String label, int durationMinutes,
            @Schema(nullable = true, description = "MEJ-12: equipo usado") Long equipmentUnitId,
            @Schema(nullable = true, example = "Ultrasonido terapéutico (US-01)") String equipmentLabel,
            @Schema(description = "MEJ-18: material usado") List<MaterialResponse> materials) {
    }

    record MaterialResponse(@Schema(example = "ELASTIC_BAND") String code,
            @Schema(example = "Banda elástica") String label) {
    }

    record HomeExerciseResponse(String code, String label, int sets, int repetitions, int timesPerDay,
            @Schema(example = "3 series de 10 repeticiones, 2 veces al día") String dosage) {
    }

}
