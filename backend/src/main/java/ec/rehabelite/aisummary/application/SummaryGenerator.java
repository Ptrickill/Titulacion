package ec.rehabelite.aisummary.application;

/**
 * Port to the language model that writes an AI summary (HU-16, D101). The production adapter is
 * {@link ClaudeSummaryGenerator}; the tests replace it, so they never call the Claude API.
 */
public interface SummaryGenerator {

    /** Whether the assistant can be used (an API key is configured). Without it, no data ever leaves the application. */
    boolean available();

    /**
     * Writes the summary of the input, the coded data of a treatment exactly as {@code GET .../ai-summaries/input}
     * shows it.
     *
     * @throws SummaryGenerationException when the model cannot answer (network, timeout, an error status, a refusal,
     *                                    a truncated or malformed answer)
     */
    GeneratedSummary generate(String input);

    /**
     * @param sections the sections of {@link SummaryFormat#CURRENT}
     * @param model    the model that answered (it may be a fallback model, not the configured one)
     */
    record GeneratedSummary(SummarySections sections, String model) {
    }

}
