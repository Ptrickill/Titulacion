package ec.rehabelite.clinicalrecords.domain.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTemplate;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTerm;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MEJ-10 (D65): when a reassessment is due, and how far a goal is. */
class ReassessmentRulesTests {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);

    @Test
    void theReassessmentIsDueWhenTheCompletedSessionsSinceTheLastAssessmentReachTheInterval() {
        assertThat(ReassessmentStatus.of(true, null, 6, 5, 0, DAY).due()).isFalse();
        assertThat(ReassessmentStatus.of(true, null, 6, 6, 0, DAY))
                .isEqualTo(new ReassessmentStatus(6, 6, 6, DAY, true));
        // The plan's interval wins; the last reassessment restarts the count
        assertThat(ReassessmentStatus.of(true, 3, 6, 8, 6, DAY).sinceLastAssessment()).isEqualTo(2);
        assertThat(ReassessmentStatus.of(true, 2, 6, 8, 6, DAY).due()).isTrue();
        // Without any assessment, or one saved before MEJ-10, the count starts at the beginning
        assertThat(ReassessmentStatus.of(true, null, 6, 7, null, null).due()).isTrue();
        // Never due in a treatment that is not active
        assertThat(ReassessmentStatus.of(false, null, 6, 20, 0, DAY).due()).isFalse();
    }

    @Test
    void aGoalIsReachedWithTheMostRecentValueOfItsMetric() {
        ExaminationData initial = examination(DAY, 90, BigDecimal.valueOf(40));
        ExaminationData reassessment = examination(DAY.plusDays(20), 125, BigDecimal.valueOf(60));

        TreatmentGoal knee = goal(GoalTemplate.IMPROVE_RANGE_OF_MOTION, null, "KNEE_FLEXION", 120);
        assertThat(GoalProgress.of(knee, List.of(initial), 5))
                .isEqualTo(new GoalProgress(BigDecimal.valueOf(90), false));
        assertThat(GoalProgress.of(knee, List.of(initial, reassessment), 5))
                .isEqualTo(new GoalProgress(BigDecimal.valueOf(125), true));

        // LEFS: a higher score is better; Oswestry: a lower one
        TreatmentGoal lefs = goal(GoalTemplate.IMPROVE_FUNCTION, null, "LEFS", 70);
        assertThat(GoalProgress.of(lefs, List.of(initial, reassessment), 5).reached()).isFalse();
        TreatmentGoal pain = goal(GoalTemplate.REDUCE_PAIN, null, null, 3);
        assertThat(GoalProgress.of(pain, List.of(), 3)).isEqualTo(new GoalProgress(BigDecimal.valueOf(3), true));
        assertThat(GoalProgress.of(pain, List.of(), 4).reached()).isFalse();
        TreatmentGoal other = goal(GoalTemplate.RETURN_TO_WORK, null, null, 0);
        assertThat(GoalProgress.of(other, List.of(initial), 1)).isEqualTo(new GoalProgress(null, false));
        TreatmentGoal unmeasured = goal(null, GoalMetric.ROM_DEGREES, "HIP_FLEXION", 100);
        assertThat(GoalProgress.of(unmeasured, List.of(initial), 1).currentValue()).isNull();
    }

    private static ExaminationData examination(LocalDate day, int kneeFlexion, BigDecimal lefs) {
        return new ExaminationData(day, List.of(), null, null,
                List.of(new RomData(RomMovement.KNEE_FLEXION, BodySide.LEFT, kneeFlexion, null),
                        new RomData(RomMovement.KNEE_FLEXION, BodySide.RIGHT, null, kneeFlexion - 20)),
                List.of(), List.of(), List.of(new ScaleData(FunctionalScale.LEFS, day, lefs)));
    }

    private static TreatmentGoal goal(GoalTemplate template, GoalMetric metric, String reference, int target) {
        GoalData data = new GoalData(GoalTerm.SHORT, template, template == null ? "Objetivo sintético" : null,
                metric, reference, template == GoalTemplate.RETURN_TO_WORK ? null : BigDecimal.valueOf(target), 6);
        return TreatmentGoal.create(1L, data, 7L, Instant.now());
    }

}
