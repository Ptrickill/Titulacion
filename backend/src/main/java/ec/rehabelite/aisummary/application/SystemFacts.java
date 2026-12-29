package ec.rehabelite.aisummary.application;

import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import java.util.ArrayList;
import java.util.List;

/**
 * What the system calculated when an AI summary was generated (MEJ-24, D178): facts, shown apart from the text of the
 * model ("Calculado por el sistema") so the physiotherapist can check it against them. Stored as JSON, encrypted.
 *
 * @param initialPainScore         the initial EVA, or null
 * @param currentPainScore         the EVA of the last completed session (or the initial one), or null
 * @param plannedSessions          the sessions of the plan, or null
 * @param goalsTotal               every goal of the treatment, also the ones with their own text
 * @param reassessmentDue          whether a reassessment was pending
 * @param sessionsSinceAssessment  the completed sessions since the last assessment
 * @param reassessmentEvery        every how many completed sessions it is reassessed
 * @param alerts                   the red flags and the contraindications answered Yes
 */
public record SystemFacts(Integer initialPainScore, Integer currentPainScore, int completedSessions,
        Integer plannedSessions, int rescheduledSessions, int missedSessions, int goalsAchieved, int goalsTotal,
        boolean reassessmentDue, long sessionsSinceAssessment, int reassessmentEvery, List<String> alerts) {

    public SystemFacts {
        alerts = alerts == null ? List.of() : List.copyOf(alerts);
    }

    static SystemFacts of(TreatmentSummary treatment, TreatmentSummaryBasis.Facts facts, SummaryInput input) {
        return new SystemFacts(treatment.initialPainScore(), facts.currentPainScore(), input.completedSessions(),
                treatment.plannedSessions(), input.rescheduledSessions(), input.missedSessions(),
                facts.goalsAchieved(), facts.goalsTotal(), facts.reassessmentDue(), facts.sessionsSinceAssessment(),
                facts.reassessmentEvery(), facts.alerts());
    }

    /** The facts as label and text, for the clinical export. */
    List<List<String>> describe() {
        List<List<String>> lines = new ArrayList<>();
        lines.add(List.of("EVA inicial y actual", score(initialPainScore) + " → " + score(currentPainScore)));
        lines.add(List.of("Asistencia", completedSessions + " realizadas"
                + (plannedSessions == null ? "" : " de " + plannedSessions + " planificadas") + ", "
                + rescheduledSessions + " reprogramadas, " + missedSessions + " no asistidas"));
        lines.add(List.of("Objetivos logrados", goalsTotal == 0 ? "Sin objetivos registrados"
                : goalsAchieved + " de " + goalsTotal));
        lines.add(List.of("Reevaluación", reassessmentDue ? "Pendiente (" + sessionsSinceAssessment
                + " sesiones realizadas desde la última valoración; se reevalúa cada " + reassessmentEvery + ")"
                : "Sin reevaluación pendiente"));
        lines.add(List.of("Alertas", alerts.isEmpty() ? "Sin alertas registradas" : String.join("; ", alerts)));
        return lines;
    }

    private static String score(Integer painScore) {
        return painScore == null ? "Sin dato" : painScore + "/10";
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SystemFacts[...]";
    }

}
