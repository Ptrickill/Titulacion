package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.PainZone.PainDepth;
import ec.rehabelite.clinicalrecords.PainZone.PainPattern;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import ec.rehabelite.clinicalrecords.domain.Severity;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Course;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Irritability;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Mechanism;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.OnsetUnit;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.PainFactor;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FactorData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.ConditionKind;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.MedicalCondition;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.PhysicalActivityLevel;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SleepQuality;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SmokingStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.WorkDemand;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.ConditionData;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.MedicationData;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.SurgeryData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.MuscleGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.PhysicalFinding;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.SpecialTest;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.TestResult;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.SpecialTestData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.StrengthData;
import ec.rehabelite.clinicalrecords.domain.assessment.GoalData;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTemplate;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTerm;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanData;
import ec.rehabelite.shared.domain.InvalidRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request bodies of the structured assessment (MEJ-08). Codes come from {@code GET /api/clinical-catalogs}; free text
 * is short. None of them prints its content.
 */
final class AssessmentRequests {

    static final int SHORT_TEXT = 150;
    static final int NOTE = 300;
    static final int LONG_NOTE = 500;

    private AssessmentRequests() {
    }

    @Schema(description = "Antecedentes del paciente")
    record BackgroundRequest(
            PhysicalActivityLevel physicalActivity,
            SmokingStatus smoking,
            SleepQuality sleepQuality,
            WorkDemand workDemand,
            @Schema(description = "Alergias: Sí/No") Boolean hasAllergies,
            @Schema(description = "Cuáles, solo con alergias") @Size(max = NOTE) String allergyDetails,
            Boolean pacemaker,
            Boolean pregnancy,
            Boolean metalImplants,
            Boolean activeCancer,
            Boolean impairedSensation,
            @Schema(nullable = true, description = "MEJ-18: anticoagulación o trastorno de la coagulación")
            Boolean anticoagulation,
            @Schema(nullable = true, description = "MEJ-18: trombosis venosa profunda (actual o reciente)")
            Boolean deepVeinThrombosis,
            @Schema(nullable = true, description = "MEJ-18: epilepsia o crisis convulsivas") Boolean epilepsy,
            @Schema(description = "Nota opcional") @Size(max = LONG_NOTE) String note,
            @Valid @Size(max = 40) List<ConditionRequest> conditions,
            @Valid @Size(max = 20) List<SurgeryRequest> surgeries,
            @Valid @Size(max = 20) List<MedicationRequest> medications) {

        BackgroundData toData() {
            return new BackgroundData(physicalActivity, smoking, sleepQuality, workDemand, hasAllergies,
                    allergyDetails, pacemaker, pregnancy, metalImplants, activeCancer, impairedSensation,
                    anticoagulation, deepVeinThrombosis, epilepsy, note,
                    map(conditions, c -> new ConditionData(c.kind(), c.condition(), c.otherText())),
                    map(surgeries, s -> new SurgeryData(s.description(), s.year())),
                    map(medications, m -> new MedicationData(m.name(), m.dosage())));
        }

        @Override
        public String toString() {
            return "BackgroundRequest[...]";
        }
    }

    record ConditionRequest(@NotNull ConditionKind kind, @NotNull MedicalCondition condition,
            @Size(max = SHORT_TEXT) String otherText) {

        @Override
        public String toString() {
            return "ConditionRequest[...]";
        }
    }

    record SurgeryRequest(@NotBlank @Size(max = SHORT_TEXT) String description,
            @Min(1900) @Max(2100) Integer year) {

        @Override
        public String toString() {
            return "SurgeryRequest[...]";
        }
    }

    record MedicationRequest(@NotBlank @Size(max = SHORT_TEXT) String name, @Size(max = 100) String dosage) {

        @Override
        public String toString() {
            return "MedicationRequest[...]";
        }
    }

    @Schema(description = "Anamnesis del tratamiento, con el motivo de consulta")
    record AnamnesisRequest(
            @Schema(description = "Motivo de consulta, corto") @NotBlank @Size(max = TreatmentRequest.CHIEF_COMPLAINT_MAX)
            String chiefComplaint,
            @Schema(description = "Tiempo de evolución: número") @Min(1) @Max(999) Integer onsetValue,
            @Schema(description = "Tiempo de evolución: unidad") OnsetUnit onsetUnit,
            Mechanism mechanism,
            @Schema(description = "Solo con el mecanismo OTHER") @Size(max = SHORT_TEXT) String mechanismOther,
            Course course,
            Irritability irritability,
            @Valid @Size(max = 40) List<FactorRequest> factors,
            @Schema(description = "Expectativas del paciente") @Size(max = NOTE) String expectations) {

        AnamnesisData toData() {
            return new AnamnesisData(onsetValue, onsetUnit, mechanism, mechanismOther, course, irritability,
                    map(factors, f -> new FactorData(f.factor(), f.otherText())), expectations);
        }

        @Override
        public String toString() {
            return "AnamnesisRequest[...]";
        }
    }

    record FactorRequest(@NotNull PainFactor factor, @Size(max = SHORT_TEXT) String otherText) {

        @Override
        public String toString() {
            return "FactorRequest[...]";
        }
    }

    @Schema(description = "Banderas rojas y amarillas respondidas Sí/No; una bandera sin respuesta queda sin evaluar")
    record FlagsRequest(@Valid @NotNull @Size(max = 20) List<FlagRequest> flags) {

        List<FlagAnswer> toAnswers() {
            return flags.stream().map(f -> new FlagAnswer(f.flag(), f.positive())).toList();
        }
    }

    record FlagRequest(@NotNull ClinicalFlag flag, @NotNull Boolean positive) {
    }

    @Schema(description = "Exploración física y escalas funcionales de la valoración inicial")
    record ExaminationRequest(
            @NotNull LocalDate assessedOn,
            @Size(max = 40) List<@NotNull PhysicalFinding> findings,
            @Size(max = NOTE) String postureNote,
            @Size(max = NOTE) String palpationNote,
            @Valid @Size(max = 80) List<RomRequest> rom,
            @Valid @Size(max = 60) List<StrengthRequest> strength,
            @Valid @Size(max = 60) List<SpecialTestRequest> specialTests,
            @Valid @Size(max = 10) List<ScaleRequest> scales) {

        ExaminationData toData() {
            return new ExaminationData(assessedOn, findings, postureNote, palpationNote,
                    map(rom, r -> new RomData(r.movement(), r.side(), r.activeDegrees(), r.passiveDegrees())),
                    map(strength, s -> new StrengthData(s.muscleGroup(), s.side(), s.grade())),
                    map(specialTests, t -> new SpecialTestData(t.test(), t.side(), t.result())),
                    map(scales, s -> new ScaleData(s.scale(), s.scoredOn(), s.score())));
        }

        @Override
        public String toString() {
            return "ExaminationRequest[...]";
        }
    }

    @Schema(description = "MEJ-10: reevaluación (goniometría, fuerza y escalas) y los objetivos que el fisioterapeuta "
            + "confirma como logrados")
    record ReassessmentRequest(
            @NotNull LocalDate assessedOn,
            @Valid @Size(max = 80) List<RomRequest> rom,
            @Valid @Size(max = 60) List<StrengthRequest> strength,
            @Valid @Size(max = 10) List<ScaleRequest> scales,
            @Schema(description = "Objetivos en curso que pasan a logrados") @Size(max = 40)
            List<@NotNull Long> achievedGoalIds) {

        ExaminationData toData() {
            return new ExaminationData(assessedOn, List.of(), null, null,
                    map(rom, r -> new RomData(r.movement(), r.side(), r.activeDegrees(), r.passiveDegrees())),
                    map(strength, s -> new StrengthData(s.muscleGroup(), s.side(), s.grade())),
                    List.of(),
                    map(scales, s -> new ScaleData(s.scale(), s.scoredOn(), s.score())));
        }

        List<Long> goalIds() {
            return achievedGoalIds == null ? List.of() : achievedGoalIds;
        }

        @Override
        public String toString() {
            return "ReassessmentRequest[...]";
        }
    }

    record RomRequest(@NotNull RomMovement movement, @NotNull BodySide side, Integer activeDegrees,
            Integer passiveDegrees) {
    }

    record StrengthRequest(@NotNull MuscleGroup muscleGroup, @NotNull BodySide side,
            @NotNull @Min(0) @Max(5) Integer grade) {
    }

    record SpecialTestRequest(@NotNull SpecialTest test, @NotNull BodySide side, @NotNull TestResult result) {
    }

    record ScaleRequest(@NotNull FunctionalScale scale, @NotNull LocalDate scoredOn,
            @NotNull @Digits(integer = 3, fraction = 1) BigDecimal score) {
    }

    @Schema(description = "Plan terapéutico: sesiones estimadas, frecuencia, diagnóstico CIF e intervenciones")
    record PlanRequest(
            @Schema(description = "MEJ-13: código CIE-10 del catálogo; desde MEJ-23, uno de los que ofrece el "
                    + "buscador (o el diagnóstico que el tratamiento ya tiene)", example = "M54.5") @NotBlank @Size(max = 7)
            String diagnosisCode,
            @Schema(description = "MEJ-13: severidad", example = "MODERATE") @NotNull Severity severity,
            @Schema(description = "Número estimado de sesiones", example = "12") @NotNull @Positive @Max(200)
            Integer plannedSessions,
            @Schema(description = "Sesiones por semana", example = "3") @Min(1) @Max(7) Integer frequencyPerWeek,
            @Schema(description = "Códigos CIF", example = "[\"b280\", \"d450\"]") @Size(max = 40)
            List<@NotBlank String> icfItems,
            @Size(max = NOTE) String icfNote,
            @Size(max = 20) List<@NotNull Intervention> interventions,
            @Schema(description = "MEJ-10: reevaluar cada N sesiones realizadas (1 a 30); null usa el valor por "
                    + "defecto de la clínica", example = "6", nullable = true)
            @Min(1) @Max(30) Integer reassessmentEvery) {

        PlanData toData() {
            List<IcfItem> items;
            try {
                items = map(icfItems, IcfItem::fromCode);
            } catch (IllegalArgumentException e) {
                throw new InvalidRequestException("Un código CIF no está en el catálogo.");
            }
            return new PlanData(frequencyPerWeek, items, icfNote, interventions, reassessmentEvery);
        }

        @Override
        public String toString() {
            return "PlanRequest[...]";
        }
    }

    @Schema(description = "Objetivo SMART; al editar, también su estado")
    record GoalRequest(
            @NotNull GoalTerm term,
            GoalTemplate template,
            @Schema(description = "Texto corto, sin plantilla") @Size(max = 200) String description,
            GoalMetric metric,
            @Schema(description = "Movimiento o escala que mide") @Size(max = 40) String metricReference,
            @Digits(integer = 4, fraction = 1) BigDecimal targetValue,
            @NotNull @Min(1) @Max(104) Integer targetWeeks,
            @Schema(description = "Solo al editar; sin él, en curso") GoalStatus status) {

        GoalData toData() {
            return new GoalData(term, template, description, metric, metricReference, targetValue, targetWeeks);
        }

        GoalStatus statusOrDefault() {
            return status == null ? GoalStatus.IN_PROGRESS : status;
        }

        @Override
        public String toString() {
            return "GoalRequest[...]";
        }
    }

    @Schema(description = "Consentimiento clínico de un procedimiento invasivo")
    record ProcedureConsentRequest(@NotNull Intervention intervention, @NotNull LocalDate consentedOn) {
    }

    @Schema(description = "Mapa del dolor (MEJ-09): las zonas con dolor; una lista vacía registra que no hay dolor")
    record PainMapRequest(@Valid @NotNull @Size(max = 60) List<PainZoneRequest> zones) {

        List<PainZone> toZones() {
            return PainZone.normalize(zones.stream().map(PainZoneRequest::toZone).toList());
        }
    }

    @Schema(description = "Zona con dolor del mapa corporal")
    record PainZoneRequest(
            @Schema(description = "Código de la zona", example = "KNEE_FRONT_LEFT") @NotNull BodyZone zone,
            @Schema(description = "Intensidad (EVA), de 0 a 10", example = "6") @NotNull @Min(0) @Max(10)
            Integer intensity,
            @Schema(description = "Tipos de dolor") @Size(max = 6) List<PainType> types,
            @Schema(description = "Constante o intermitente") PainPattern pattern,
            @Schema(description = "Superficial o profundo") PainDepth depth,
            @Schema(description = "Zona hacia la que irradia") BodyZone radiatesTo) {

        PainZone toZone() {
            return new PainZone(zone, intensity, types, pattern, depth, radiatesTo);
        }
    }

    private static <T, R> List<R> map(List<T> values, java.util.function.Function<T, R> mapper) {
        return values == null ? List.of() : values.stream().map(mapper).toList();
    }

}
