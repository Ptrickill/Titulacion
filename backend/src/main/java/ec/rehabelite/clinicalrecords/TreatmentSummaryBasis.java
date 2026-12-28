package ec.rehabelite.clinicalrecords;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The starting point of a treatment for an AI summary (HU-16, D98; MEJ-24, D173): only coded data (options of the
 * catalogs, numbers and what the system calculates from them), already written in Spanish. Never a free text the
 * physiotherapist wrote ("Otro" shows without its detail, and a goal with its own text is left out), nor a name, an
 * identification, a date (only the day of the treatment), the contact, the insurer, the allergies, the yellow flags or
 * a file. Every datum here is named in the privacy notice, section "Resúmenes con inteligencia artificial".
 *
 * @param status               the status in Spanish: "En valoración", "En curso", "Finalizado" or "Abandonado"; null
 *                             when the treatment does not exist
 * @param severity             the severity in Spanish ("Moderada"), or null while it is being assessed
 * @param frequencyPerWeek     sessions per week of the plan, or null when not recorded
 * @param plannedInterventions labels of the interventions of the plan, in the order of the catalog
 * @param icfItems             the ICF categories of the plan ("b280 Sensación de dolor")
 * @param goals                the goals chosen from a template, one line each with its progress
 * @param profile              the patient, the medical history, the anamnesis and the alerts, one block each
 * @param assessments          the initial assessment and the reassessments, in chronological order, each measure with
 *                             its change against the previous one and the initial one
 * @param reassessment         whether a reassessment is due and why; null when the treatment does not exist
 * @param examTypes            the types of the recorded exams ("Radiografía"), without how many there are
 * @param facts                what the system calculates from the assessment, shown apart from the text of the model
 */
public record TreatmentSummaryBasis(String status, String severity, Integer frequencyPerWeek,
        List<String> plannedInterventions, List<String> icfItems, List<String> goals, List<CodedBlock> profile,
        List<CodedBlock> assessments, String reassessment, List<String> examTypes, Facts facts) {

    public TreatmentSummaryBasis {
        plannedInterventions = List.copyOf(plannedInterventions);
        icfItems = List.copyOf(icfItems);
        goals = List.copyOf(goals);
        profile = List.copyOf(profile);
        assessments = List.copyOf(assessments);
        examTypes = List.copyOf(examTypes);
    }

    /** A titled list of coded lines. */
    public record CodedBlock(String title, List<String> lines) {

        public CodedBlock {
            lines = List.copyOf(lines);
        }

        /** Never print clinical data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "CodedBlock[lines=" + lines.size() + "]";
        }
    }

    /**
     * @param currentPainScore       the EVA of the last completed session, or the initial one; null without either
     * @param goalsAchieved          the goals of the treatment already achieved
     * @param goalsTotal             all its goals, also the ones with their own text
     * @param reassessmentDue        whether a reassessment is pending
     * @param sessionsSinceAssessment the completed sessions after the last assessment
     * @param reassessmentEvery      every how many completed sessions it is reassessed
     * @param alerts                 the red flags and the contraindications answered Yes
     */
    public record Facts(Integer currentPainScore, int goalsAchieved, int goalsTotal, boolean reassessmentDue,
            long sessionsSinceAssessment, int reassessmentEvery, List<String> alerts) {

        public static final Facts NONE = new Facts(null, 0, 0, false, 0, 0, List.of());

        public Facts {
            alerts = List.copyOf(alerts);
        }

        /** Never print clinical data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Facts[...]";
        }
    }

    /** "día 15 del tratamiento", or "3 días antes del tratamiento": never the date itself. */
    public static String dayOf(LocalDate startDate, LocalDate date) {
        long days = ChronoUnit.DAYS.between(startDate, date);
        if (days >= 0) {
            return "día " + (days + 1) + " del tratamiento";
        }
        return days == -1 ? "1 día antes del tratamiento" : -days + " días antes del tratamiento";
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TreatmentSummaryBasis[...]";
    }

}
