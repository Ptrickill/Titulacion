package ec.rehabelite.portal.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Response bodies of the patient portal API. */
final class PortalResponses {

    private PortalResponses() {
    }

    @Schema(description = "Diagnóstico CIE-10")
    record DiagnosisResponse(@Schema(example = "M51.2") String code, String description) {
    }

    @Schema(description = "Tratamiento del paciente autenticado")
    record PortalTreatmentResponse(
            Long id,
            @Schema(nullable = true, description = "MEJ-13: null en un tratamiento abandonado durante su valoración "
                    + "(\"Sin diagnóstico (valoración no completada)\")") DiagnosisResponse diagnosis,
            @Schema(allowableValues = {"ACTIVE", "COMPLETED", "ABANDONED"}) String status,
            @Schema(description = "Si el tratamiento está activo") boolean active,
            @Schema(description = "Fecha de inicio: la de la evaluación inicial") LocalDate startDate,
            @Schema(description = "Nombre del fisioterapeuta responsable vigente; null si no tiene")
            String responsibleName,
            @Schema(description = "Sesiones del plan terapéutico; null sin plan (MEJ-13)", nullable = true)
            Integer plannedSessions,
            @Schema(description = "Sesiones realizadas (COMPLETED)") long completedSessions) {
    }

    @Schema(description = "Punto de la evolución del dolor")
    record PainPointResponse(
            @Schema(example = "Sesión 3", description = "\"Evaluación inicial\" o \"Sesión N\"") String label,
            LocalDate date,
            @Schema(description = "Escala EVA, 0 a 10") int painScore,
            @Schema(description = "Correlativo de la sesión; null en la evaluación inicial") Integer sequenceNumber) {
    }

    @Schema(description = "MEJ-10: ejercicio para casa", example = "{\"name\": \"Puente de glúteos\", "
            + "\"dosage\": \"3 series de 10 repeticiones, 2 veces al día\"}")
    record PortalHomeExerciseResponse(String name, String dosage) {
    }

    @Schema(description = "Sesión de un tratamiento del paciente autenticado, sin las observaciones clínicas ni la "
            + "evolución, que son de uso interno, ni la comparación, la tolerancia o las mediciones (MEJ-10). Las "
            + "actividades nombran las intervenciones aplicadas")
    record PortalSessionResponse(
            @Schema(description = "Número correlativo de la sesión en el tratamiento") int sequenceNumber,
            LocalDate sessionDate,
            @Schema(type = "string", example = "09:30:00") LocalTime sessionTime,
            String sessionType,
            @Schema(description = "Fisioterapeuta que registró la sesión; null si la cuenta ya no existe")
            String responsibleName,
            @Schema(description = "Escala EVA, 0 a 10") int painScore,
            String activitiesPerformed,
            @Schema(allowableValues = {"COMPLETED", "RESCHEDULED", "NO_SHOW"}) String status,
            @Schema(description = "Indicaciones para el paciente; null si la sesión no tiene")
            String patientInstructions,
            @Schema(description = "MEJ-10: ejercicios para casa con su dosis")
            List<PortalHomeExerciseResponse> homeExercises) {

        @Override
        public String toString() {
            return "PortalSessionResponse[sequenceNumber=" + sequenceNumber + "]";
        }

    }

    @Schema(description = "Última indicación registrada para el paciente")
    record PortalInstructionResponse(
            String instructions,
            @Schema(description = "Fecha de la sesión en que se registró") LocalDate sessionDate,
            @Schema(description = "Correlativo de esa sesión") int sequenceNumber,
            @Schema(description = "Fisioterapeuta que la registró; null si la cuenta ya no existe")
            String responsibleName) {

        @Override
        public String toString() {
            return "PortalInstructionResponse[sequenceNumber=" + sequenceNumber + "]";
        }

    }

    @Schema(description = "Mapa del dolor de la evolución, solo con las zonas y su intensidad (MEJ-09)")
    record PortalPainMapResponse(
            @Schema(example = "Sesión 3", description = "\"Evaluación inicial\" o \"Sesión N\"") String label,
            LocalDate date,
            @Schema(description = "Zonas con dolor; vacía si no hay dolor") List<PortalPainZoneResponse> zones) {
    }

    @Schema(description = "Zona con dolor: solo su código y su intensidad, sin tipos ni irradiación")
    record PortalPainZoneResponse(@Schema(example = "KNEE_FRONT_LEFT") String zone,
            @Schema(description = "Escala EVA, 0 a 10") int intensity) {
    }

    @Schema(description = "Avance de un tratamiento del paciente autenticado")
    record TreatmentProgressResponse(
            Long treatmentId,
            @Schema(description = "Sesiones realizadas (COMPLETED); las reprogramadas y las inasistencias no cuentan")
            int completedSessions,
            @Schema(description = "Sesiones del plan terapéutico; null sin plan (MEJ-13)", nullable = true)
            Integer plannedSessions,
            @Schema(description = "Realizadas sobre planificadas, redondeado hacia abajo y con tope de 100",
                    minimum = "0", maximum = "100")
            int percentage,
            @Schema(description = "EVA de la evaluación inicial, 0 a 10; null en un tratamiento abandonado durante "
                    + "su valoración (MEJ-13), y entonces la curva no tiene el punto inicial", nullable = true)
            Integer initialPainScore,
            @Schema(description = "EVA de la última sesión realizada; null si aún no hay ninguna")
            Integer lastPainScore,
            @Schema(description = "EVA inicial menos la última, en puntos: positiva si el dolor bajó, negativa si "
                    + "subió; null si aún no hay sesiones realizadas")
            Integer painReduction,
            @Schema(description = "Evaluación inicial seguida de las sesiones COMPLETED en orden cronológico; las "
                    + "sesiones RESCHEDULED y NO_SHOW no son puntos de la curva")
            List<PainPointResponse> painCurve) {
    }

}
