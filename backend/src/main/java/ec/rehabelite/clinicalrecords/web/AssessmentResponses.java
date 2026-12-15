package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.PainZone;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Response bodies of the structured assessment (MEJ-08). Only the physiotherapist receives them. Codes are the ones of
 * {@code GET /api/clinical-catalogs}; the calculated values (percentage of the range, band of a scale) come with them.
 */
final class AssessmentResponses {

    private AssessmentResponses() {
    }

    /** A code with its Spanish label. */
    record Labeled(String code, String label) {
    }

    @Schema(description = "Valoración fisioterapéutica completa del tratamiento")
    record AssessmentResponse(
            HeaderResponse header,
            @Schema(description = "Por qué la valoración es de solo lectura, o null si se puede editar", nullable = true)
            String editBlocked,
            @Schema(nullable = true) BackgroundResponse background,
            AnamnesisResponse anamnesis,
            List<FlagResponse> flags,
            @Schema(nullable = true) ExaminationResponse initialAssessment,
            @Schema(nullable = true, description = "Mapa del dolor de la valoración inicial (MEJ-09): sus zonas, vacío "
                    + "si no hay dolor, o null si no se registró")
            List<PainZoneResponse> initialPainMap,
            PlanResponse plan,
            List<GoalResponse> goals,
            List<ProcedureConsentResponse> procedureConsents,
            @Schema(description = "Textos libres del registro anterior a MEJ-08, de solo lectura")
            List<LegacyNoteResponse> legacyNotes,
            @Schema(description = "MEJ-10: cuándo toca la próxima reevaluación") ReassessmentResponse reassessment) {
    }

    @Schema(description = "MEJ-10: reevaluación cada N sesiones realizadas desde la última valoración")
    record ReassessmentResponse(
            @Schema(description = "Cada cuántas sesiones realizadas: la del plan o la de la clínica") int every,
            @Schema(description = "Sesiones realizadas de todo el tratamiento") long completedSessions,
            @Schema(description = "Sesiones realizadas desde la última valoración") long sinceLastAssessment,
            @Schema(nullable = true, description = "Día de la última valoración") LocalDate lastAssessedOn,
            @Schema(description = "Reevaluación pendiente (solo en un tratamiento activo)") boolean due) {
    }

    @Schema(description = "MEJ-10: una valoración de la comparación (la inicial o una reevaluación)")
    record AssessmentPointResponse(
            Long id,
            @Schema(description = "INITIAL o REASSESSMENT") String kind,
            LocalDate assessedOn,
            @Schema(nullable = true, description = "Sesiones realizadas al valorar; null antes de MEJ-10")
            Integer completedSessionsAt,
            @Schema(description = "Goniometría, fuerza y escalas; las escalas sin bandas traen su cambio frente a la "
                    + "valoración inicial") ExaminationResponse examination) {
    }

    @Schema(description = "MEJ-10: un objetivo con su valor actual y si alcanza la meta (sugerencia de \"Logrado\")")
    record GoalProgressResponse(GoalResponse goal, @Schema(nullable = true) BigDecimal currentValue,
            boolean reached) {
    }

    @Schema(description = "MEJ-10: comparación de la valoración inicial con las reevaluaciones")
    record ComparisonResponse(
            Long treatmentId,
            boolean active,
            @Schema(description = "EVA de la última sesión realizada o, sin sesiones, la inicial; null sin ninguna",
                    nullable = true) Integer currentPainScore,
            ReassessmentResponse reassessment,
            @Schema(description = "En orden cronológico, la inicial primero") List<AssessmentPointResponse> assessments,
            List<GoalProgressResponse> goals) {
    }

    @Schema(description = "Cabecera fija: paciente, tratamiento, EVA actual y alertas")
    record HeaderResponse(
            Long patientId,
            String firstName,
            String lastName,
            String nationalId,
            String identification,
            int age,
            Long treatmentId,
            Long clinicalRecordId,
            @Schema(allowableValues = {"IN_ASSESSMENT", "ACTIVE", "COMPLETED", "ABANDONED"}) String status,
            boolean active,
            LocalDate startDate,
            @Schema(nullable = true, description = "MEJ-13: null hasta guardar \"Diagnóstico y plan\"")
            String diagnosisCode,
            @Schema(nullable = true) String diagnosisDescription,
            @Schema(nullable = true) String severity,
            String chiefComplaint,
            @Schema(nullable = true, description = "MEJ-13: la mayor intensidad del mapa del dolor inicial (0 sin "
                    + "dolor); null hasta registrarlo") Integer initialPainScore,
            @Schema(description = "EVA de la última sesión realizada o, sin sesiones, la inicial; null sin ninguna",
                    nullable = true) Integer currentPainScore,
            @Schema(nullable = true) Integer plannedSessions,
            @Schema(nullable = true) String responsibleName,
            AlertsResponse alerts,
            @Schema(description = "MEJ-13: lo que falta para empezar el tratamiento en valoración (DIAGNOSIS, "
                    + "SEVERITY, PLAN, PAIN_MAP); vacía en los demás estados")
            List<String> missingToStart) {
    }

    @Schema(description = "Alergias, banderas rojas positivas y contraindicaciones en Sí")
    record AlertsResponse(
            @Schema(nullable = true) Boolean hasAllergies,
            @Schema(nullable = true) String allergyDetails,
            List<Labeled> redFlags,
            List<Labeled> contraindications,
            @Schema(description = "Alguna bandera roja en Sí: \"Derivación médica sugerida\"")
            boolean medicalReferralSuggested) {
    }

    record BackgroundResponse(
            String physicalActivity,
            String smoking,
            String sleepQuality,
            String workDemand,
            Boolean hasAllergies,
            String allergyDetails,
            Boolean pacemaker,
            Boolean pregnancy,
            Boolean metalImplants,
            Boolean activeCancer,
            Boolean impairedSensation,
            @Schema(nullable = true, description = "MEJ-18") Boolean anticoagulation,
            @Schema(nullable = true, description = "MEJ-18") Boolean deepVeinThrombosis,
            @Schema(nullable = true, description = "MEJ-18") Boolean epilepsy,
            String note,
            List<ConditionResponse> conditions,
            List<SurgeryResponse> surgeries,
            List<MedicationResponse> medications) {
    }

    record ConditionResponse(String kind, String condition, String otherText) {
    }

    record SurgeryResponse(String description, Integer year) {
    }

    record MedicationResponse(String name, String dosage) {
    }

    record AnamnesisResponse(
            String chiefComplaint,
            Integer onsetValue,
            String onsetUnit,
            String mechanism,
            String mechanismOther,
            String course,
            String irritability,
            List<FactorResponse> factors,
            String expectations) {
    }

    record FactorResponse(String factor, String group, String otherText) {
    }

    record FlagResponse(String flag, String group, boolean positive) {
    }

    record ExaminationResponse(
            LocalDate assessedOn,
            List<String> findings,
            String postureNote,
            String palpationNote,
            List<RomResponse> rom,
            List<StrengthResponse> strength,
            List<SpecialTestResponse> specialTests,
            List<ScaleResponse> scales) {
    }

    @Schema(description = "Rango de un movimiento con su comparación con el rango normal")
    record RomResponse(
            String movement,
            String side,
            Integer activeDegrees,
            Integer passiveDegrees,
            int normalDegrees,
            @Schema(nullable = true) RomEvaluationResponse active,
            @Schema(nullable = true) RomEvaluationResponse passive) {
    }

    @Schema(description = "Porcentaje del rango normal (null en la extensión de codo y rodilla) y su grado")
    record RomEvaluationResponse(@Schema(nullable = true) Integer percent, String grade, String gradeLabel,
            String tone, String label) {
    }

    record StrengthResponse(String muscleGroup, String side, int grade) {
    }

    record SpecialTestResponse(String test, String side, String result) {
    }

    @Schema(description = "Puntaje de una escala con su interpretación calculada")
    record ScaleResponse(
            String scale,
            LocalDate scoredOn,
            BigDecimal score,
            @Schema(nullable = true, description = "Banda (Oswestry, NDI, Lysholm)") BandResponse band,
            @Schema(nullable = true, description = "Cambio frente a la valoración inicial (QuickDASH, LEFS)")
            BigDecimal change,
            @Schema(nullable = true) BigDecimal minimalImportantChange,
            @Schema(nullable = true) Boolean improvement,
            @Schema(nullable = true) Boolean meaningful) {
    }

    record BandResponse(String label, String tone) {
    }

    record PlanResponse(
            @Schema(nullable = true, description = "MEJ-13: el diagnóstico CIE-10 del tratamiento") String diagnosisCode,
            @Schema(nullable = true) String diagnosisDescription,
            @Schema(nullable = true, description = "MEJ-13: la severidad del tratamiento") String severity,
            @Schema(nullable = true) Integer plannedSessions, Integer frequencyPerWeek, List<String> icfItems,
            String icfNote, List<String> interventions,
            @Schema(nullable = true, description = "MEJ-10: reevaluar cada N sesiones; null usa el de la clínica")
            Integer reassessmentEvery,
            @Schema(description = "MEJ-13: el estado del tratamiento después de guardar (pasa a ACTIVE al completar "
                    + "la valoración)") String treatmentStatus) {
    }

    record GoalResponse(Long id, String term, String template, String description, String metric,
            String metricReference, BigDecimal targetValue, int targetWeeks, String status, LocalDate achievedOn) {
    }

    record ProcedureConsentResponse(Long id, String intervention, LocalDate consentedOn,
            @Schema(nullable = true) String recordedByName) {
    }

    record LegacyNoteResponse(String label, String value) {
    }

    @Schema(description = "Zona con dolor del mapa corporal (MEJ-09)")
    record PainZoneResponse(String zone, int intensity, List<String> types, @Schema(nullable = true) String pattern,
            @Schema(nullable = true) String depth, @Schema(nullable = true) String radiatesTo) {

        static PainZoneResponse of(PainZone zone) {
            return new PainZoneResponse(zone.zone().name(), zone.intensity(),
                    zone.types().stream().map(Enum::name).toList(), name(zone.pattern()), name(zone.depth()),
                    name(zone.radiatesTo()));
        }

        static List<PainZoneResponse> of(List<PainZone> zones) {
            return zones.stream().map(PainZoneResponse::of).toList();
        }

        private static String name(Enum<?> value) {
            return value == null ? null : value.name();
        }
    }

}
