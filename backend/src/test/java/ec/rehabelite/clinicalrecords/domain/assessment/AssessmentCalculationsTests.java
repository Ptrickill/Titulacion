package ec.rehabelite.clinicalrecords.domain.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.PainFactor;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTemplate;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTerm;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import ec.rehabelite.clinicalrecords.domain.assessment.RomEvaluation.Grade;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MEJ-08: the calculations of the assessment and the rules of its data. */
class AssessmentCalculationsTests {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

    @Test
    void theRangeIsAPercentageOfTheNormalWithItsGrade() {
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 180)).isEqualTo(
                new RomEvaluation(100, Grade.NORMAL, "100 %"));
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 162).grade()).isEqualTo(Grade.NORMAL);
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 161).grade()).isEqualTo(Grade.MILD);
        // 126 / 180 = 70 %
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 126).grade()).isEqualTo(Grade.MILD);
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 125).grade()).isEqualTo(Grade.MODERATE);
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 90).grade()).isEqualTo(Grade.MODERATE);
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, 89).grade()).isEqualTo(Grade.SEVERE);
        assertThat(RomEvaluation.of(RomMovement.HIP_FLEXION, -5).percent()).isZero();
        // Beyond the normal range it is still normal
        assertThat(RomEvaluation.of(RomMovement.ANKLE_DORSIFLEXION, 25)).isEqualTo(
                new RomEvaluation(125, Grade.NORMAL, "125 %"));
        assertThat(RomEvaluation.of(RomMovement.SHOULDER_FLEXION, null).grade()).isNull();
    }

    @Test
    void aMovementWhoseNormalIsZeroShowsTheDeficitInsteadOfAPercentage() {
        assertThat(RomEvaluation.of(RomMovement.KNEE_EXTENSION, -15)).isEqualTo(
                new RomEvaluation(null, Grade.EXTENSION_DEFICIT, "Déficit de 15°"));
        assertThat(RomEvaluation.of(RomMovement.ELBOW_EXTENSION, 0).grade()).isEqualTo(Grade.FULL_EXTENSION);
        assertThat(RomEvaluation.of(RomMovement.ELBOW_EXTENSION, 5).label()).isEqualTo("Hiperextensión de 5°");
    }

    @Test
    void aScaleWithBandsGivesTheBandOfTheScore() {
        assertThat(band(FunctionalScale.OSWESTRY, "20")).isEqualTo("Discapacidad mínima");
        assertThat(band(FunctionalScale.OSWESTRY, "21")).isEqualTo("Discapacidad moderada");
        assertThat(band(FunctionalScale.OSWESTRY, "100")).isEqualTo("Postrado o exagerando los síntomas");
        assertThat(band(FunctionalScale.NDI, "4")).isEqualTo("Sin discapacidad");
        assertThat(band(FunctionalScale.NDI, "14.5")).isEqualTo("Discapacidad moderada");
        assertThat(band(FunctionalScale.LYSHOLM, "64.9")).isEqualTo("Malo");
        assertThat(band(FunctionalScale.LYSHOLM, "95")).isEqualTo("Excelente");
    }

    @Test
    void everyScoreOfAScaleWithBandsHasOneBand() {
        for (FunctionalScale scale : List.of(FunctionalScale.OSWESTRY, FunctionalScale.NDI, FunctionalScale.LYSHOLM)) {
            for (BigDecimal score = scale.min(); score.compareTo(scale.max()) <= 0;
                    score = score.add(new BigDecimal("0.1"))) {
                BigDecimal value = score;
                assertThat(scale.bands().stream().filter(band -> band.contains(value)))
                        .as("%s %s", scale, value).hasSize(1);
            }
        }
    }

    @Test
    void aScaleWithoutBandsComparesItsChangeWithTheMinimalImportantChange() {
        BigDecimal mic = new BigDecimal("8");
        ScaleReading initial = ScaleReading.of(FunctionalScale.QUICK_DASH, new BigDecimal("40"), null, mic);
        assertThat(initial.band()).isNull();
        assertThat(initial.change()).isNull();
        assertThat(initial.minimalImportantChange()).isEqualByComparingTo("8");

        // QuickDASH: lower is better
        ScaleReading better = ScaleReading.of(FunctionalScale.QUICK_DASH, new BigDecimal("30"), new BigDecimal("40"),
                mic);
        assertThat(better.change()).isEqualByComparingTo("-10");
        assertThat(better.improvement()).isTrue();
        assertThat(better.meaningful()).isTrue();
        ScaleReading small = ScaleReading.of(FunctionalScale.QUICK_DASH, new BigDecimal("45"), new BigDecimal("40"),
                mic);
        assertThat(small.improvement()).isFalse();
        assertThat(small.meaningful()).isFalse();
        // LEFS: higher is better
        ScaleReading lefs = ScaleReading.of(FunctionalScale.LEFS, new BigDecimal("50"), new BigDecimal("41"),
                new BigDecimal("9"));
        assertThat(lefs.improvement()).isTrue();
        assertThat(lefs.meaningful()).isTrue();
    }

    @Test
    void theExaminationChecksTheSideOfEachMeasurement() {
        assertThatThrownBy(() -> new RomData(RomMovement.HIP_FLEXION, BodySide.NONE, 90, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Indique el lado (izquierdo o derecho) de Cadera y pelvis · Flexión.");
        assertThatThrownBy(() -> new RomData(RomMovement.CERVICAL_FLEXION, BodySide.LEFT, 30, null))
                .hasMessage("Columna cervical · Flexión no tiene lado.");
        assertThatThrownBy(() -> new RomData(RomMovement.HIP_FLEXION, BodySide.LEFT, null, null))
                .hasMessage("Registre el rango activo o el pasivo de cada movimiento.");
        assertThatThrownBy(() -> new ScaleData(FunctionalScale.LEFS, DAY, new BigDecimal("81")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> new ExaminationData(DAY, List.of(), null, null,
                List.of(new RomData(RomMovement.HIP_FLEXION, BodySide.LEFT, 90, null),
                        new RomData(RomMovement.HIP_FLEXION, BodySide.LEFT, 80, null)),
                List.of(), List.of(), List.of()))
                .hasMessage("Un movimiento se repite en el mismo lado.");
    }

    @Test
    void theDataIsNormalizedSoTheSameContentIsEqual() {
        ExaminationData first = new ExaminationData(DAY,
                List.of(ExaminationCatalog.PhysicalFinding.EDEMA, ExaminationCatalog.PhysicalFinding.FORWARD_HEAD),
                "  nota  ", " ", List.of(), List.of(), List.of(),
                List.of(new ScaleData(FunctionalScale.NDI, DAY, new BigDecimal("12")),
                        new ScaleData(FunctionalScale.OSWESTRY, DAY, new BigDecimal("20.04"))));
        ExaminationData second = new ExaminationData(DAY,
                List.of(ExaminationCatalog.PhysicalFinding.FORWARD_HEAD, ExaminationCatalog.PhysicalFinding.EDEMA),
                "nota", null, List.of(), List.of(), List.of(),
                List.of(new ScaleData(FunctionalScale.OSWESTRY, DAY, new BigDecimal("20.0")),
                        new ScaleData(FunctionalScale.NDI, DAY, new BigDecimal("12.0"))));
        assertThat(first).isEqualTo(second);
        assertThat(AnamnesisData.normalizeFlags(List.of(new FlagAnswer(ClinicalFlag.WORK_CONFLICT, true),
                new FlagAnswer(ClinicalFlag.FEVER, false))))
                .extracting(FlagAnswer::flag).containsExactly(ClinicalFlag.FEVER, ClinicalFlag.WORK_CONFLICT);
    }

    @Test
    void theAnamnesisAndTheHistoryNeedTheTextOfOther() {
        assertThatThrownBy(() -> new AnamnesisData.FactorData(PainFactor.OTHER_AGGRAVATING, " "))
                .hasMessage("Escriba cuál es el otro factor.");
        assertThat(new AnamnesisData.FactorData(PainFactor.SITTING, "ignorado").otherText()).isNull();
        BackgroundData background = new BackgroundData(null, null, null, null, false, "Polen", true, null, false,
                null, true, null, false, true, null, null, null, null);
        assertThat(background.allergyDetails()).as("no details without allergies").isNull();
        assertThat(background.contraindications())
                .containsExactlyInAnyOrder(Contraindication.PACEMAKER, Contraindication.IMPAIRED_SENSATION,
                        Contraindication.EPILEPSY);
    }

    @Test
    void aGoalHasATargetInsideTheRangeOfItsMetric() {
        GoalData pain = new GoalData(GoalTerm.SHORT, GoalTemplate.REDUCE_PAIN, null, GoalMetric.OTHER, "X",
                new BigDecimal("3"), 4);
        assertThat(pain.metric()).as("the template fixes the metric").isEqualTo(GoalMetric.PAIN_SCORE);
        assertThat(pain.metricReference()).isNull();
        assertThatThrownBy(() -> new GoalData(GoalTerm.SHORT, GoalTemplate.REDUCE_PAIN, null, null, null,
                new BigDecimal("11"), 4)).hasMessage("La EVA meta va de 0 a 10.");
        assertThatThrownBy(() -> new GoalData(GoalTerm.LONG, GoalTemplate.IMPROVE_RANGE_OF_MOTION, null, null,
                "UNKNOWN", new BigDecimal("90"), 6)).hasMessage("Elija el movimiento que mide el objetivo.");
        assertThat(new GoalData(GoalTerm.LONG, null, "Correr 5 km", GoalMetric.OTHER, null, null, 12).targetValue())
                .isNull();
        assertThatThrownBy(() -> new GoalData(GoalTerm.LONG, null, null, GoalMetric.OTHER, null, null, 12))
                .hasMessage("Elija una plantilla o escriba el objetivo.");
    }

    @Test
    void theCatalogsHaveUniqueCodesAndTheIcfItemsTheirCode() {
        assertThat(new HashSet<>(Arrays.stream(IcfItem.values()).map(IcfItem::code).toList()))
                .hasSize(IcfItem.values().length);
        assertThat(IcfItem.fromCode("b280")).isEqualTo(IcfItem.B280);
        assertThat(Arrays.stream(RomMovement.values()).filter(m -> m.normalDegrees() == 0))
                .containsExactlyInAnyOrder(RomMovement.ELBOW_EXTENSION, RomMovement.KNEE_EXTENSION);
        assertThat(PlanCatalog.Intervention.DRY_NEEDLING.invasive()).isTrue();
        assertThat(Arrays.stream(PlanCatalog.Intervention.values()).filter(PlanCatalog.Intervention::invasive))
                .containsExactly(PlanCatalog.Intervention.DRY_NEEDLING);
    }

    private static String band(FunctionalScale scale, String score) {
        return ScaleReading.of(scale, new BigDecimal(score), null, null).band().label();
    }

}
