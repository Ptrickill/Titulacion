package ec.rehabelite.aisummary.application;

/**
 * The model could not write a summary. The message only names the kind of failure (an HTTP status, the type of a
 * network error, a refusal...), never the input, the answer nor anything about the patient.
 */
public class SummaryGenerationException extends RuntimeException {

    public SummaryGenerationException(String failure) {
        super(failure);
    }

}
