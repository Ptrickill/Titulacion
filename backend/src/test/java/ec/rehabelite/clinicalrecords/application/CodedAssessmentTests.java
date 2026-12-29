package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.CodedBlock;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Course;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Mechanism;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.OnsetUnit;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.PainFactor;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FactorData;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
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
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** MEJ-24: the coded lines of the assessment for an AI summary, with the changes the system calculates. */
class CodedAssessmentTests {

    private static final LocalDate START = LocalDate.of(2026, 9, 1);

    @ParameterizedTest
    @CsvSource({"0, 0 a 9 años", "9, 0 a 9 años", "10, 10 a 19 años", "47, 40 a 49 años", "89, 80 a 89 años",
            "90, 90 años o más", "100, 90 años o más"})
    void theAgeGoesByDecades(int age, String range) {
        assertThat(CodedAssessment.patient(age, "FEMALE")).containsExactly("Rango de edad: " + range, "Sexo: Mujer");
        assertThat(CodedAssessment.patient(age, "MALE")).contains("Sexo: Hombre");
    }

    @ParameterizedTest
    @CsvSource({"1, DAYS, 1 día", "3, WEEKS, 21 días", "2, MONTHS, 60 días", "1, YEARS, 365 días"})
    void theOnsetIsSaidInDaysBeforeTheTreatment(int value, OnsetUnit unit, String days) {
        assertThat(CodedAssessment.anamnesis(new AnamnesisData(value, unit, null, null, null, null, List.of(), null)))
                .containsExactly("Inicio del problema: aproximadamente " + days + " antes del tratamiento");
    }

    @Test
    void theAnamnesisNamesTheOtherOptionsWithoutTheirText() {
        assertThat(CodedAssessment.anamnesis(new AnamnesisData(null, null, Mechanism.OTHER, "Texto libre uno",
                Course.WORSENING, null, List.of(new FactorData(PainFactor.SITTING, null),
                        new FactorData(PainFactor.OTHER_RELIEVING, "Texto libre dos"),
                        new FactorData(PainFactor.MORNING_STIFFNESS, null)), "Texto libre tres")))
                .containsExactly("Mecanismo: Otro (sin detalle)", "Evolución: Empeora", "Lo agrava: Estar sentado",
                        "Lo alivia: Otro (sin detalle)", "Patrón de 24 horas: Rigidez matinal");
    }

    @Test
    void eachMeasureSaysItsChangeAgainstThePreviousAssessmentAndTheInitialOne() {
        Assessment initial = assessment(AssessmentKind.INITIAL, 0, 60, 3, "50");
        Assessment first = assessment(AssessmentKind.REASSESSMENT, 20, 100, 4, "45");
        Assessment second = assessment(AssessmentKind.REASSESSMENT, 40, 95, 4, "30");

        List<CodedBlock> blocks = CodedAssessment.assessments(List.of(initial, first, second), START,
                scale -> scale == FunctionalScale.QUICK_DASH ? BigDecimal.valueOf(8) : null);

        assertThat(blocks).extracting(CodedBlock::title).containsExactly("Valoración inicial · día 1 del tratamiento",
                "Reevaluación 1 · día 21 del tratamiento", "Reevaluación 2 · día 41 del tratamiento");
        assertThat(blocks.get(0).lines()).containsExactly(
                "Goniometría · Rodilla flexión (derecho): activo 60° (44 % del normal, limitación severa); normal 135°",
                "Fuerza (Daniels) · Extensores de rodilla (derecho): 3/5",
                "Prueba especial · Lachman (derecho): positiva",
                "Escala · QuickDASH (miembro superior): 50 " + FunctionalScale.QUICK_DASH.unit() + " (de 0 a 100, más es peor)");
        assertThat(blocks.get(1).lines()).contains(
                "Goniometría · Rodilla flexión (derecho): activo 100° (74 % del normal, limitación leve); normal 135°; "
                        + "cambio +40° frente a la valoración inicial",
                "Fuerza (Daniels) · Extensores de rodilla (derecho): 4/5; cambio +1 frente a la valoración inicial")
                .anySatisfy(line -> assertThat(line).startsWith("Escala · QuickDASH (miembro superior): 45").contains(
                        "no alcanza el cambio mínimo importante (8), mejora; cambio -5 frente a la valoración inicial"));
        assertThat(blocks.get(2).lines()).contains(
                "Goniometría · Rodilla flexión (derecho): activo 95° (70 % del normal, limitación leve); normal 135°; "
                        + "cambio -5° frente a la reevaluación 1 y +35° frente a la valoración inicial",
                "Fuerza (Daniels) · Extensores de rodilla (derecho): 4/5; cambio 0 frente a la reevaluación 1 y +1 "
                        + "frente a la valoración inicial")
                .anySatisfy(line -> assertThat(line).startsWith("Escala · QuickDASH (miembro superior): 30").contains(
                        ", alcanza el cambio mínimo importante (8), mejora; cambio -15 frente a la reevaluación 1 y "
                                + "-20 frente a la valoración inicial"));
        // The notes and the findings of the posture and the palpation, which the notice does not name, stay out
        assertThat(blocks.toString() + blocks.stream().map(CodedBlock::lines).toList())
                .doesNotContain("Nota libre", "Escoliosis", "2026");
    }

    @Test
    void aMeasureTheLastAssessmentSkippedIsComparedWithTheOneThatHadIt() {
        Assessment initial = create(AssessmentKind.INITIAL, 0, List.of(knee(60)), List.of());
        Assessment first = create(AssessmentKind.REASSESSMENT, 10, List.of(), List.of(
                new StrengthData(MuscleGroup.TRUNK_FLEXORS, BodySide.NONE, 4)));
        Assessment second = create(AssessmentKind.REASSESSMENT, 20, List.of(knee(80)), List.of());

        List<CodedBlock> blocks = CodedAssessment.assessments(List.of(initial, first, second), START, scale -> null);

        assertThat(blocks.get(1).lines()).containsExactly("Fuerza (Daniels) · Flexores de tronco: 4/5");
        assertThat(blocks.get(2).lines()).singleElement().asString()
                .endsWith("; cambio +20° frente a la valoración inicial");
    }

    @Test
    void aMovementWhoseNormalIsZeroSaysItsDeficit() {
        Assessment initial = create(AssessmentKind.INITIAL, 0,
                List.of(new RomData(RomMovement.KNEE_EXTENSION, BodySide.LEFT, -10, 0)), List.of());

        assertThat(CodedAssessment.assessments(List.of(initial), START, scale -> null).getFirst().lines())
                .containsExactly("Goniometría · Rodilla extensión (izquierdo): activo -10° (déficit de 10°), pasivo 0° "
                        + "(extensión completa); normal 0°");
    }

    @Test
    void theReassessmentSaysWhetherItIsPending() {
        assertThat(CodedAssessment.reassessment(new ReassessmentStatus(6, 7, 7, START, true), true))
                .isEqualTo("pendiente (cada 6 sesiones realizadas; 7 desde la última valoración)");
        assertThat(CodedAssessment.reassessment(new ReassessmentStatus(6, 7, 1, START, false), true))
                .startsWith("todavía no corresponde");
        assertThat(CodedAssessment.reassessment(new ReassessmentStatus(6, 7, 7, START, false), false))
                .isEqualTo("no corresponde (el tratamiento no está en curso)");
    }

    private static Assessment assessment(AssessmentKind kind, int day, int degrees, int grade, String score) {
        LocalDate date = START.plusDays(day);
        return Assessment.create(1L, kind, new ExaminationData(date, List.of(PhysicalFinding.SCOLIOSIS),
                "Nota libre de postura", "Nota libre de palpación", List.of(knee(degrees)),
                List.of(new StrengthData(MuscleGroup.KNEE_EXTENSORS, BodySide.RIGHT, grade)),
                List.of(new SpecialTestData(SpecialTest.LACHMAN, BodySide.RIGHT, TestResult.POSITIVE)),
                List.of(new ScaleData(FunctionalScale.QUICK_DASH, date, new BigDecimal(score)))), 0, 9L,
                Instant.EPOCH);
    }

    private static Assessment create(AssessmentKind kind, int day, List<RomData> rom, List<StrengthData> strength) {
        return Assessment.create(1L, kind, new ExaminationData(START.plusDays(day), List.of(), null, null, rom,
                strength, List.of(), List.of()), 0, 9L, Instant.EPOCH);
    }

    private static RomData knee(int degrees) {
        return new RomData(RomMovement.KNEE_FLEXION, BodySide.RIGHT, degrees, null);
    }

}
