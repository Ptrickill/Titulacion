package ec.rehabelite.clinicalrecords;

import java.util.List;

/**
 * The starting point of a treatment for an AI summary (HU-16, D98): only coded data of the plan, never a free text
 * the physiotherapist wrote (a custom goal shows as such, without its text) nor anything that identifies the patient.
 *
 * @param status               the status in Spanish: "En valoración", "En curso", "Finalizado" or "Abandonado"; null
 *                             when the treatment does not exist
 * @param severity             the severity in Spanish ("Moderada"), or null while it is being assessed
 * @param frequencyPerWeek     sessions per week of the plan, or null when not recorded
 * @param plannedInterventions labels of the interventions of the plan, in the order of the catalog
 * @param goals                the SMART goals as one line each, e.g. "Corto plazo: Reducir el dolor · meta 3 (EVA) ·
 *                             4 semanas · en curso"
 */
public record TreatmentSummaryBasis(String status, String severity, Integer frequencyPerWeek,
        List<String> plannedInterventions, List<String> goals) {

    public TreatmentSummaryBasis {
        plannedInterventions = List.copyOf(plannedInterventions);
        goals = List.copyOf(goals);
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TreatmentSummaryBasis[...]";
    }

}
