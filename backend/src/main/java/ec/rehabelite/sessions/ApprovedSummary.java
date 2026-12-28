package ec.rehabelite.sessions;

import java.time.Instant;
import java.util.List;

/**
 * An approved AI summary of the sessions of a treatment (HU-17, D110), as the reviewer left it: who generated it and
 * when, who approved it and when, what it covers and its sections, each one plain text with its Spanish title.
 *
 * @param model               the model that wrote it, or null in a summary written before HU-16
 * @param sessionsIncluded    how many sessions it read, or null as the model
 * @param lastSessionSequence the most recent session it read, or null as the model
 * @param edited              whether the reviewer changed the text of the model
 * @param systemFacts         what the system calculated when it was generated (MEJ-24), each as its label and its text;
 *                            empty in the summaries before it
 */
public record ApprovedSummary(Instant generatedAt, Long generatedById, Instant reviewedAt, Long reviewedById,
        String model, Integer sessionsIncluded, Integer lastSessionSequence, boolean edited, List<Section> systemFacts,
        List<Section> sections) {

    public ApprovedSummary {
        systemFacts = List.copyOf(systemFacts);
        sections = List.copyOf(sections);
    }

    /** A section of the summary, e.g. "Evolución del dolor" and its text. */
    public record Section(String title, String text) {
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "ApprovedSummary[reviewedAt=" + reviewedAt + "]";
    }

}
