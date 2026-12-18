package ec.rehabelite.aisummary.application;

import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.sessions.CodedSessionView;
import ec.rehabelite.sessions.CodedSessionView.CodedDetail;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The input of an AI summary (HU-16, D98, D99): the coded data of a treatment and its sessions as Spanish text, exactly
 * what is sent to the model and what the physiotherapist can read first. Only catalog values and numbers: no names,
 * national ID, ids, dates (a session says its day of the treatment), free text the physiotherapist wrote, yellow flags,
 * pain map nor progress status.
 *
 * @param text                the text sent to the model
 * @param sessionsIncluded    how many sessions it has, whatever their status
 * @param lastSessionSequence the sequence number of the most recent session; 0 without sessions
 * @param completedSessions   how many of them took place
 */
public record SummaryInput(String text, int sessionsIncluded, int lastSessionSequence, int completedSessions) {

    static final String NO_DATA = "Sin dato";

    public static SummaryInput of(TreatmentSummary treatment, TreatmentSummaryBasis basis,
            List<CodedSessionView> sessions) {
        StringBuilder text = new StringBuilder("Tratamiento\n");
        line(text, "Diagnóstico CIE-10", treatment.diagnosisCode() == null ? null
                : treatment.diagnosisCode() + " " + treatment.diagnosisDescription());
        line(text, "Estado", basis.status());
        line(text, "Gravedad", basis.severity());
        line(text, "EVA inicial", treatment.initialPainScore() == null ? null : treatment.initialPainScore() + "/10");
        line(text, "Sesiones planificadas", treatment.plannedSessions());
        line(text, "Frecuencia prevista", basis.frequencyPerWeek() == null ? null
                : basis.frequencyPerWeek() + " por semana");
        line(text, "Intervenciones previstas", basis.plannedInterventions().isEmpty() ? null
                : String.join(", ", basis.plannedInterventions()));

        text.append("\nObjetivos\n");
        if (basis.goals().isEmpty()) {
            text.append("- Sin objetivos registrados\n");
        }
        basis.goals().forEach(goal -> text.append("- ").append(goal).append('\n'));

        text.append("\nSesiones registradas (").append(sessions.size()).append(")\n");
        if (sessions.isEmpty()) {
            text.append("- Sin sesiones registradas\n");
        }
        int completed = 0;
        int last = 0;
        for (CodedSessionView session : sessions) {
            long day = ChronoUnit.DAYS.between(treatment.startDate(), session.sessionDate()) + 1;
            text.append("Sesión ").append(session.sequenceNumber()).append(" · día ").append(day)
                    .append(" del tratamiento · ").append(statusLabel(session.status()));
            if (session.completed()) {
                completed++;
                text.append(" · EVA ").append(session.painScore()).append("/10");
            }
            text.append('\n');
            for (CodedDetail detail : session.details()) {
                text.append("  - ").append(detail.label()).append(": ").append(detail.text()).append('\n');
            }
            last = Math.max(last, session.sequenceNumber());
        }
        return new SummaryInput(text.toString().stripTrailing(), sessions.size(), last, completed);
    }

    private static void line(StringBuilder text, String label, Object value) {
        text.append("- ").append(label).append(": ").append(value == null ? NO_DATA : value).append('\n');
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "COMPLETED" -> "Realizada";
            case "RESCHEDULED" -> "Reprogramada";
            case "NO_SHOW" -> "No asistió";
            default -> status;
        };
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SummaryInput[sessionsIncluded=" + sessionsIncluded + "]";
    }

}
