import { Examination, Goal, ScaleOption } from './assessment-api';

/** How far a goal is: its current value (null without one) and whether it reaches its target. */
export interface GoalReading {
  currentValue: number | null;
  reached: boolean;
}

/**
 * MEJ-10 (D65): the same rules as the backend's GoalProgress, so the reassessment suggests "Logrado" while the new
 * values are typed:
 * - EVA: the current pain score, reached at or below the target;
 * - degrees: the best range of the movement (active, or passive without it, on any side) in the most recent
 *   assessment that measured it, reached at or above the target;
 * - scale: the most recent score, reached at or below the target when a higher score is worse, at or above otherwise;
 * - other: never suggested.
 *
 * @param assessments in chronological order; the reassessment being typed goes last
 */
export function goalProgress(
  goal: Goal,
  assessments: Examination[],
  currentPainScore: number,
  scales: ScaleOption[],
): GoalReading {
  const target = goal.targetValue;
  const newestFirst = [...assessments].reverse();
  switch (goal.metric) {
    case 'PAIN_SCORE':
      return { currentValue: currentPainScore, reached: target !== null && currentPainScore <= target };
    case 'ROM_DEGREES': {
      for (const assessment of newestFirst) {
        const values = assessment.rom
          .filter((row) => row.movement === goal.metricReference)
          .map((row) => row.activeDegrees ?? row.passiveDegrees)
          .filter((value): value is number => value !== null && value !== undefined);
        if (values.length > 0) {
          const best = Math.max(...values);
          return { currentValue: best, reached: target !== null && best >= target };
        }
      }
      return { currentValue: null, reached: false };
    }
    case 'SCALE_SCORE': {
      const higherIsWorse =
        scales.find((scale) => scale.code === goal.metricReference)?.higherIsWorse ?? false;
      for (const assessment of newestFirst) {
        const score = assessment.scales.find((row) => row.scale === goal.metricReference)?.score;
        if (score !== undefined && score !== null) {
          const reached =
            target !== null && (higherIsWorse ? score <= target : score >= target);
          return { currentValue: score, reached };
        }
      }
      return { currentValue: null, reached: false };
    }
    default:
      return { currentValue: null, reached: false };
  }
}
