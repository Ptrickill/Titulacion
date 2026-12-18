package ec.rehabelite.clinicalrecords.domain.assessment;

import java.time.LocalDate;

/**
 * When the next reassessment of a treatment is due (MEJ-10, D65): every {@code every} completed sessions since the
 * last assessment (the initial one or the last reassessment). Without any assessment, the sessions count from the
 * start of the treatment. Only an ACTIVE treatment has a reassessment due.
 *
 * @param every             every how many completed sessions: the plan's, or the application default
 * @param completedSessions the completed sessions of the whole treatment
 * @param sinceLastAssessment the completed sessions after the last assessment
 * @param lastAssessedOn    the day of the last assessment, or null without one
 * @param due               whether the reassessment is pending
 */
public record ReassessmentStatus(int every, long completedSessions, long sinceLastAssessment,
        LocalDate lastAssessedOn, boolean due) {

    /**
     * @param planEvery the plan's value, or null to use {@code defaultEvery}
     * @param completedAtLastAssessment the completed sessions when the last assessment was made; null without one,
     *        or for an assessment saved before MEJ-10 (counts as 0)
     */
    public static ReassessmentStatus of(boolean active, Integer planEvery, int defaultEvery, long completedSessions,
            Integer completedAtLastAssessment, LocalDate lastAssessedOn) {
        int every = planEvery == null ? defaultEvery : planEvery;
        int baseline = completedAtLastAssessment == null ? 0 : completedAtLastAssessment;
        long since = Math.max(0, completedSessions - baseline);
        return new ReassessmentStatus(every, completedSessions, since, lastAssessedOn, active && since >= every);
    }

}
