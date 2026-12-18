import { fakeCatalog, fakeExamination, fakeGoal } from './assessment-testing';
import { goalProgress } from './goal-progress';

describe('goalProgress (MEJ-10)', () => {
  const scales = fakeCatalog().scales;
  const initial = fakeExamination('2026-10-01', 120, 3, 40);
  const later = fakeExamination('2026-10-20', 165, 4, 18);

  it('reads the most recent range of the movement and reaches at or above the target', () => {
    expect(goalProgress(fakeGoal(), [initial], 5, scales)).toEqual({ currentValue: 120, reached: false });
    expect(goalProgress(fakeGoal(), [initial, later], 5, scales)).toEqual({
      currentValue: 165,
      reached: true,
    });
  });

  it('reaches a scale where a higher score is worse at or below the target', () => {
    const oswestry = fakeGoal({ metric: 'SCALE_SCORE', metricReference: 'OSWESTRY', targetValue: 20 });
    expect(goalProgress(oswestry, [initial], 5, scales).reached).toBe(false);
    expect(goalProgress(oswestry, [initial, later], 5, scales)).toEqual({
      currentValue: 18,
      reached: true,
    });
  });

  it('reads the current EVA for a pain goal and never suggests another kind of goal', () => {
    const pain = fakeGoal({ metric: 'PAIN_SCORE', metricReference: null, targetValue: 3 });
    expect(goalProgress(pain, [], 3, scales)).toEqual({ currentValue: 3, reached: true });
    expect(goalProgress(pain, [], 4, scales).reached).toBe(false);
    const other = fakeGoal({ metric: 'OTHER', metricReference: null, targetValue: null });
    expect(goalProgress(other, [initial], 1, scales)).toEqual({ currentValue: null, reached: false });
    const unmeasured = fakeGoal({ metricReference: 'TRUNK_FLEXION' });
    expect(goalProgress(unmeasured, [initial], 1, scales).currentValue).toBeNull();
  });
});
