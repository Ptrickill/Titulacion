package ec.rehabelite.aisummary.application;

import java.util.Arrays;
import java.util.List;

/**
 * The five sections of an AI summary (HU-16, adjustment C), the structured output the model must follow. Each one is
 * plain text: the frontend shows it as is, never as Markdown or HTML. Stored as JSON in ai_summaries.
 *
 * @param painEvolution     evolution of the pain (EVA)
 * @param treatmentResponse response to the treatment: comparison, tolerance, measurements and goals
 * @param interventions     interventions applied and home exercises
 * @param attendance        attendance against the planned sessions
 * @param pointsToReview    points the physiotherapist may want to review
 */
public record SummarySections(String painEvolution, String treatmentResponse, String interventions,
        String attendance, String pointsToReview) {

    /** The Spanish titles of the sections, in their order, as the frontend shows them. */
    public static final List<String> TITLES = List.of("Evolución del dolor", "Respuesta al tratamiento",
            "Intervenciones", "Asistencia", "Puntos a revisar");

    /** The texts of the sections, in the order of {@link #TITLES}. */
    public List<String> texts() {
        return Arrays.asList(painEvolution, treatmentResponse, interventions, attendance, pointsToReview);
    }

    /** The same sections without the blank space around each text (HU-17: the reviewer's edition). */
    public SummarySections stripped() {
        return new SummarySections(strip(painEvolution), strip(treatmentResponse), strip(interventions),
                strip(attendance), strip(pointsToReview));
    }

    private static String strip(String section) {
        return section == null ? null : section.strip();
    }

    /** Whether every section has text. */
    public boolean complete() {
        return hasText(painEvolution) && hasText(treatmentResponse) && hasText(interventions)
                && hasText(attendance) && hasText(pointsToReview);
    }

    private static boolean hasText(String section) {
        return section != null && !section.isBlank();
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SummarySections[...]";
    }

}
