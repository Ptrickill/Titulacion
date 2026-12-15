package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.PainZone.PainDepth;
import ec.rehabelite.clinicalrecords.PainZone.PainPattern;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog;
import ec.rehabelite.clinicalrecords.domain.assessment.RomEvaluation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The clinical catalogs of the structured assessment (MEJ-08), with their Spanish labels: the codes the database keeps
 * and the frontend sends. Only the physiotherapist; reference values, not patient data, so it is not audited. The
 * catalogs live in the code: a new option needs a release, not a migration.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Valoración fisioterapéutica")
class ClinicalCatalogController {

    private final AssessmentWebMapper mapper;

    record Option(String code, String label) {
    }

    record GroupedOption(String code, String label, String group) {
    }

    record PainFactorOption(String code, String label, String group, boolean other) {
    }

    record MovementOption(String code, String label, String region, int normalDegrees, boolean sided) {
    }

    record SidedOption(String code, String label, String region, boolean sided) {
    }

    record BandOption(BigDecimal min, BigDecimal max, String label, String tone) {
    }

    record ScaleOption(String code, String label, String unit, BigDecimal min, BigDecimal max,
            boolean higherIsWorse, List<BandOption> bands,
            @Schema(nullable = true, description = "Cambio mínimo importante (QuickDASH, LEFS), a validar")
            BigDecimal minimalImportantChange) {
    }

    record IcfOption(String code, String title, String component) {
    }

    record InterventionOption(String code, String label, @Schema(nullable = true) String equipmentType,
            boolean invasive, @Schema(description = "MEJ-18: grupo de la intervención") String group) {
    }

    record TemplateOption(String code, String label, String metric) {
    }

    @Schema(description = "Umbrales del porcentaje del rango normal (a validar por la clínica)")
    record RomThresholds(int normalFrom, int mildFrom, int moderateFrom) {
    }

    @Schema(description = "Catálogos de la valoración fisioterapéutica")
    record ClinicalCatalogResponse(
            List<Option> physicalActivityLevels,
            List<Option> smokingStatuses,
            List<Option> sleepQualities,
            List<Option> workDemands,
            List<Option> conditionKinds,
            List<Option> medicalConditions,
            List<Option> contraindications,
            List<Option> onsetUnits,
            List<Option> mechanisms,
            List<Option> courses,
            List<Option> irritabilities,
            List<Option> factorGroups,
            List<PainFactorOption> painFactors,
            List<GroupedOption> flags,
            List<Option> bodySides,
            List<Option> bodyRegions,
            List<GroupedOption> findings,
            List<MovementOption> movements,
            RomThresholds romThresholds,
            List<SidedOption> muscleGroups,
            List<SidedOption> specialTests,
            List<Option> testResults,
            List<ScaleOption> scales,
            List<Option> icfComponents,
            List<IcfOption> icfItems,
            List<InterventionOption> interventions,
            List<Option> goalTerms,
            List<Option> goalMetrics,
            List<TemplateOption> goalTemplates,
            List<Option> goalStatuses,
            @Schema(description = "MEJ-09: zonas del mapa corporal con su vista, región y lado")
            List<BodyZoneOption> bodyZones,
            List<Option> bodyViews,
            List<Option> bodyZoneRegions,
            List<Option> painTypes,
            List<Option> painPatterns,
            List<Option> painDepths,
            @Schema(description = "MEJ-10: plantillas de ejercicios para casa con su región")
            List<GroupedOption> homeExercises,
            @Schema(description = "MEJ-18: grupos de las intervenciones") List<Option> interventionGroups,
            @Schema(description = "MEJ-18: material no reservable que se usa en una intervención de la sesión")
            List<Option> materials) {
    }

    record BodyZoneOption(String code, String label, String view, String region, String side) {
    }

    @GetMapping(path = "/api/clinical-catalogs", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Catálogos de la valoración",
            description = "Opciones con sus etiquetas: antecedentes, anamnesis, banderas, hallazgos, movimientos con su "
                    + "rango normal, grupos musculares, pruebas especiales por región, escalas funcionales con sus "
                    + "bandas o su cambio mínimo importante, CIF, intervenciones, objetivos y, desde MEJ-09, las zonas "
                    + "del mapa corporal y los tipos de dolor y, desde MEJ-10, las plantillas de ejercicios para "
                    + "casa y, desde MEJ-18, los grupos de las intervenciones y el material. Los textos de los cuestionarios no se reproducen. Solo fisioterapeuta; no se audita.")
    @ApiResponse(responseCode = "200", description = "Catálogos")
    ResponseEntity<ClinicalCatalogResponse> catalogs() {
        ClinicalCatalogResponse response = new ClinicalCatalogResponse(
                options(BackgroundCatalog.PhysicalActivityLevel.values()),
                options(BackgroundCatalog.SmokingStatus.values()),
                options(BackgroundCatalog.SleepQuality.values()),
                options(BackgroundCatalog.WorkDemand.values()),
                options(BackgroundCatalog.ConditionKind.values()),
                options(BackgroundCatalog.MedicalCondition.values()),
                Arrays.stream(Contraindication.values()).map(c -> new Option(c.name(), c.label())).toList(),
                options(AnamnesisCatalog.OnsetUnit.values()),
                options(AnamnesisCatalog.Mechanism.values()),
                options(AnamnesisCatalog.Course.values()),
                options(AnamnesisCatalog.Irritability.values()),
                options(AnamnesisCatalog.FactorGroup.values()),
                Arrays.stream(AnamnesisCatalog.PainFactor.values())
                        .map(f -> new PainFactorOption(f.name(), f.label(), f.group().name(), f.isOther())).toList(),
                Arrays.stream(AnamnesisCatalog.ClinicalFlag.values())
                        .map(f -> new GroupedOption(f.name(), f.label(), f.group().name())).toList(),
                options(ExaminationCatalog.BodySide.values()),
                options(ExaminationCatalog.BodyRegion.values()),
                Arrays.stream(ExaminationCatalog.PhysicalFinding.values())
                        .map(f -> new GroupedOption(f.name(), f.label(), f.group().name())).toList(),
                Arrays.stream(ExaminationCatalog.RomMovement.values())
                        .map(m -> new MovementOption(m.name(), m.label(), m.region().name(), m.normalDegrees(),
                                m.sided())).toList(),
                new RomThresholds(RomEvaluation.NORMAL_FROM, RomEvaluation.MILD_FROM, RomEvaluation.MODERATE_FROM),
                Arrays.stream(ExaminationCatalog.MuscleGroup.values())
                        .map(g -> new SidedOption(g.name(), g.label(), g.region().name(), g.sided())).toList(),
                Arrays.stream(ExaminationCatalog.SpecialTest.values())
                        .map(t -> new SidedOption(t.name(), t.label(), t.region().name(), t.sided())).toList(),
                options(ExaminationCatalog.TestResult.values()),
                Arrays.stream(FunctionalScale.values()).map(this::scale).toList(),
                options(PlanCatalog.IcfComponent.values()),
                Arrays.stream(PlanCatalog.IcfItem.values())
                        .map(i -> new IcfOption(i.code(), i.title(), i.component().name())).toList(),
                Arrays.stream(PlanCatalog.Intervention.values())
                        .map(i -> new InterventionOption(i.name(), i.label(),
                                i.equipmentType() == null ? null : i.equipmentType().name(), i.invasive(),
                                i.group().name()))
                        .toList(),
                options(PlanCatalog.GoalTerm.values()),
                options(PlanCatalog.GoalMetric.values()),
                Arrays.stream(PlanCatalog.GoalTemplate.values())
                        .map(t -> new TemplateOption(t.name(), t.label(), t.metric().name())).toList(),
                options(PlanCatalog.GoalStatus.values()),
                Arrays.stream(BodyZone.values())
                        .map(z -> new BodyZoneOption(z.name(), z.label(), z.view().name(), z.region().name(),
                                z.side().name())).toList(),
                Arrays.stream(BodyZone.View.values()).map(v -> new Option(v.name(), v.label())).toList(),
                Arrays.stream(BodyZone.Region.values()).map(r -> new Option(r.name(), r.label())).toList(),
                Arrays.stream(PainType.values()).map(t -> new Option(t.name(), t.label())).toList(),
                Arrays.stream(PainPattern.values()).map(p -> new Option(p.name(), p.label())).toList(),
                Arrays.stream(PainDepth.values()).map(d -> new Option(d.name(), d.label())).toList(),
                Arrays.stream(PlanCatalog.HomeExercise.values())
                        .map(e -> new GroupedOption(e.name(), e.label(), e.region().name())).toList(),
                options(PlanCatalog.InterventionGroup.values()),
                options(PlanCatalog.Material.values()));
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate()).body(response);
    }

    private ScaleOption scale(FunctionalScale scale) {
        return new ScaleOption(scale.name(), scale.label(), scale.unit(), scale.min(), scale.max(),
                scale.higherIsWorse(),
                scale.bands().stream().map(b -> new BandOption(b.min(), b.max(), b.label(), b.tone())).toList(),
                mapper.minimalImportantChange(scale));
    }

    private static List<Option> options(CatalogOption[] values) {
        return Arrays.stream(values).map(option -> new Option(option.name(), option.label())).toList();
    }

}
