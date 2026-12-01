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
            List<LegacyNoteResponse> legacyNotes) {
    }

    @Schema(description = "Cabecera fija: paciente, tratamiento, EVA actual y alertas")
    record HeaderResponse(
            Long patientId,
            String firstName,
            String lastName,
            String nationalId,
            int age,
            Long treatmentId,
            Long clinicalRecordId,
            String status,
            boolean active,
            LocalDate startDate,
            String diagnosisCode,
            String diagnosisDescription,
            String severity,
            String chiefComplaint,
            int initialPainScore,
            @Schema(description = "EVA de la última sesión realizada o, sin sesiones, la inicial") int currentPainScore,
            int plannedSessions,
            @Schema(nullable = true) String responsibleName,
            AlertsResponse alerts) {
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

    record PlanResponse(int plannedSessions, Integer frequencyPerWeek, List<String> icfItems, String icfNote,
            List<String> interventions) {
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
