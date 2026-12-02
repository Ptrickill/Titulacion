package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * How far a SMART goal is (MEJ-10, D65): its current value and whether it reaches its target, so a reassessment
 * suggests marking it achieved; the physiotherapist confirms it. The current value is:
 * <ul>
 * <li>EVA: the pain score of the last completed session (or the initial one); reached at or below the target;</li>
 * <li>degrees: the best range of the movement (active, or passive without it, on any side) in the most recent
 * assessment that measured it; reached at or above the target;</li>
 * <li>scale: the most recent score of the scale; reached at or below the target when a higher score is worse, at or
 * above it otherwise;</li>
 * <li>other: none, never suggested.</li>
 * </ul>
 * The frontend repeats these rules while the reassessment is being typed ({@code goal-progress.ts}).
 *
 * @param currentValue the current value, or null when there is none
 */
public record GoalProgress(BigDecimal currentValue, boolean reached) {

    private static final GoalProgress NONE = new GoalProgress(null, false);

    /**
     * @param assessments      the assessments of the treatment in chronological order (the initial one first)
     * @param currentPainScore the EVA of the last completed session or the initial one; null without either
     */
    public static GoalProgress of(TreatmentGoal goal, List<ExaminationData> assessments, Integer currentPainScore) {
        BigDecimal target = goal.getTargetValue();
        return switch (goal.getMetric()) {
            case PAIN_SCORE -> {
                if (currentPainScore == null) {
                    // MEJ-13: no initial EVA yet (the initial pain map was not recorded)
                    yield NONE;
                }
                BigDecimal current = BigDecimal.valueOf(currentPainScore);
                yield new GoalProgress(current, target != null && current.compareTo(target) <= 0);
            }
            case ROM_DEGREES -> assessments.reversed().stream()
                    .map(assessment -> bestRange(assessment.rom(), goal.getMetricReference()))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .map(current -> new GoalProgress(current, target != null && current.compareTo(target) >= 0))
                    .orElse(NONE);
            case SCALE_SCORE -> assessments.reversed().stream()
                    .flatMap(assessment -> assessment.scales().stream())
                    .filter(scale -> scale.scale().name().equals(goal.getMetricReference()))
                    .findFirst()
                    .map(scale -> new GoalProgress(scale.score(), target != null && reaches(scale, target)))
                    .orElse(NONE);
            case OTHER -> NONE;
        };
    }

    private static BigDecimal bestRange(List<RomData> rom, String movement) {
        return rom.stream()
                .filter(measurement -> measurement.movement().name().equals(movement))
                .map(measurement -> measurement.activeDegrees() != null ? measurement.activeDegrees()
                        : measurement.passiveDegrees())
                .filter(Objects::nonNull)
                .max(Integer::compare)
                .map(BigDecimal::valueOf)
                .orElse(null);
    }

    private static boolean reaches(ScaleData scale, BigDecimal target) {
        FunctionalScale catalog = scale.scale();
        int comparison = scale.score().compareTo(target);
        return catalog.higherIsWorse() ? comparison <= 0 : comparison >= 0;
    }

}
