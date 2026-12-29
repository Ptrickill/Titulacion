package ec.rehabelite.aisummary.application;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.RecordedPainMap;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.CodedBlock;
import ec.rehabelite.sessions.CodedSessionView;
import ec.rehabelite.sessions.CodedSessionView.CodedDetail;
import ec.rehabelite.sessions.SessionPainMap;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The input of an AI summary (HU-16, D98, D99; MEJ-24, D173): the coded data of a treatment, its assessments, its pain
 * maps and its sessions as Spanish text, exactly what is sent to the model and what the physiotherapist can read first.
 * Only catalog values, numbers and what the system calculates from them, each one named in the privacy notice: no names,
 * identification, ids, dates (an event says its day of the treatment), age (only its decade), free text the
 * physiotherapist wrote, yellow flags, insurer, files nor progress status.
 *
 * @param text                the text sent to the model
 * @param sessionsIncluded    how many sessions it has, whatever their status
 * @param lastSessionSequence the sequence number of the most recent session; 0 without sessions
 * @param completedSessions   how many of them took place
 * @param rescheduledSessions how many were rescheduled
 * @param missedSessions      how many the patient did not attend
 */
public record SummaryInput(String text, int sessionsIncluded, int lastSessionSequence, int completedSessions,
        int rescheduledSessions, int missedSessions) {

    static final String NO_DATA = "Sin dato";
    private static final String COMPLETED = "COMPLETED";
    private static final String RESCHEDULED = "RESCHEDULED";
    private static final String NO_SHOW = "NO_SHOW";

    /**
     * @param initialPainMap  the pain map of the initial assessment, or null when it was not recorded
     * @param sessionPainMaps the pain maps of the sessions, in chronological order
     */
    public static SummaryInput of(TreatmentSummary treatment, TreatmentSummaryBasis basis,
            RecordedPainMap initialPainMap, List<SessionPainMap> sessionPainMaps, List<CodedSessionView> sessions) {
        int completed = count(sessions, COMPLETED);
        int rescheduled = count(sessions, RESCHEDULED);
        int missed = count(sessions, NO_SHOW);
        StringBuilder text = new StringBuilder();
        treatment(text, treatment, basis);
        basis.profile().forEach(block -> block(text, block));
        list(text, "Objetivos de las plantillas", basis.goals());
        if (basis.assessments().isEmpty()) {
            list(text, "Valoraciones", List.of());
        }
        basis.assessments().forEach(block -> block(text, block));
        list(text, "Mapa del dolor por zonas", painMaps(treatment.startDate(), initialPainMap, sessionPainMaps));
        list(text, "Tipos de examen registrados", basis.examTypes());
        list(text, "Asistencia", List.of(
                "Realizadas: " + completed + (treatment.plannedSessions() == null ? ""
                        : " de " + treatment.plannedSessions() + " planificadas"),
                "Reprogramadas: " + rescheduled,
                "No asistió: " + missed,
                "Reevaluación: " + (basis.reassessment() == null ? NO_DATA : basis.reassessment())));
        sessions(text, treatment.startDate(), sessions);
        return new SummaryInput(text.toString().strip(), sessions.size(),
                sessions.stream().mapToInt(CodedSessionView::sequenceNumber).max().orElse(0), completed, rescheduled,
                missed);
    }

    private static void treatment(StringBuilder text, TreatmentSummary treatment, TreatmentSummaryBasis basis) {
        text.append("Tratamiento\n");
        line(text, "Diagnóstico CIE-10", treatment.diagnosisCode() == null ? null
                : treatment.diagnosisCode() + " " + treatment.diagnosisDescription());
        line(text, "Estado", basis.status());
        line(text, "Gravedad", basis.severity());
        line(text, "EVA inicial", treatment.initialPainScore() == null ? null : treatment.initialPainScore() + "/10");
        line(text, "Sesiones planificadas", treatment.plannedSessions());
        line(text, "Frecuencia prevista", basis.frequencyPerWeek() == null ? null
                : basis.frequencyPerWeek() + " por semana");
        line(text, "Intervenciones previstas", joined(basis.plannedInterventions()));
        line(text, "Categorías CIF", joined(basis.icfItems()));
    }

    private static void sessions(StringBuilder text, LocalDate startDate, List<CodedSessionView> sessions) {
        text.append("\nSesiones registradas (").append(sessions.size()).append(")\n");
        if (sessions.isEmpty()) {
            text.append("- ").append(NO_DATA).append('\n');
        }
        for (CodedSessionView session : sessions) {
            text.append("Sesión ").append(session.sequenceNumber()).append(" · ")
                    .append(TreatmentSummaryBasis.dayOf(startDate, session.sessionDate())).append(" · ")
                    .append(statusLabel(session.status()));
            if (session.completed()) {
                text.append(" · EVA ").append(session.painScore()).append("/10");
            }
            text.append('\n');
            for (CodedDetail detail : session.details()) {
                text.append("  - ").append(detail.label()).append(": ").append(detail.text()).append('\n');
            }
        }
    }

    /** The initial map, the most recent one and, between them, the change of each zone. */
    private static List<String> painMaps(LocalDate startDate, RecordedPainMap initial, List<SessionPainMap> sessions) {
        List<String> lines = new ArrayList<>();
        if (initial != null) {
            lines.add("Valoración inicial (" + TreatmentSummaryBasis.dayOf(startDate, initial.assessedOn()) + "): "
                    + zones(initial.zones()));
        }
        if (!sessions.isEmpty()) {
            SessionPainMap latest = sessions.getLast();
            lines.add("Más reciente, sesión " + latest.sequenceNumber() + " ("
                    + TreatmentSummaryBasis.dayOf(startDate, latest.sessionDate()) + "): " + zones(latest.zones()));
            if (initial != null) {
                lines.add("Cambio por zona: " + changes(initial.zones(), latest.zones()));
            }
        }
        return lines;
    }

    private static String zones(List<PainZone> zones) {
        return zones.isEmpty() ? "sin dolor" : String.join("; ", zones.stream()
                .map(zone -> zone.zone().labelWithView() + ": " + zone.details()).toList());
    }

    /** "Rodilla izquierda (frente): de EVA 6 a 3"; a zone in only one of the maps is new or no longer hurts. */
    private static String changes(List<PainZone> before, List<PainZone> after) {
        Map<BodyZone, Integer> initial = intensities(before);
        Map<BodyZone, Integer> latest = intensities(after);
        Set<BodyZone> zones = EnumSet.noneOf(BodyZone.class);
        zones.addAll(initial.keySet());
        zones.addAll(latest.keySet());
        if (zones.isEmpty()) {
            return "sin dolor en ambos mapas";
        }
        return String.join("; ", zones.stream().map(zone -> zone.labelWithView() + ": "
                + change(initial.get(zone), latest.get(zone))).toList());
    }

    private static String change(Integer before, Integer after) {
        if (before == null) {
            return "zona nueva, EVA " + after;
        }
        if (after == null) {
            return "de EVA " + before + " a sin dolor";
        }
        return before.equals(after) ? "sin cambio, EVA " + after : "de EVA " + before + " a " + after;
    }

    private static Map<BodyZone, Integer> intensities(List<PainZone> zones) {
        Map<BodyZone, Integer> intensities = new EnumMap<>(BodyZone.class);
        zones.forEach(zone -> intensities.put(zone.zone(), zone.intensity()));
        return intensities;
    }

    private static int count(List<CodedSessionView> sessions, String status) {
        return (int) sessions.stream().filter(session -> session.status().equals(status)).count();
    }

    private static void block(StringBuilder text, CodedBlock block) {
        list(text, block.title(), block.lines());
    }

    /** A titled list; without lines it says so, so the model never fills the gap. */
    private static void list(StringBuilder text, String title, List<String> lines) {
        text.append('\n').append(title).append('\n');
        if (lines.isEmpty()) {
            text.append("- ").append(NO_DATA).append('\n');
        }
        lines.forEach(line -> text.append("- ").append(line).append('\n'));
    }

    private static void line(StringBuilder text, String label, Object value) {
        text.append("- ").append(label).append(": ").append(value == null ? NO_DATA : value).append('\n');
    }

    private static String joined(List<String> values) {
        return values.isEmpty() ? null : String.join(", ", values);
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case COMPLETED -> "Realizada";
            case RESCHEDULED -> "Reprogramada";
            case NO_SHOW -> "No asistió";
            default -> status;
        };
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SummaryInput[sessionsIncluded=" + sessionsIncluded + "]";
    }

}
