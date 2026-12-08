package ec.rehabelite.aisummary.domain;

/** Values of ai_summaries.status: a summary waits for review until a physiotherapist approves or discards it. */
public enum AiSummaryStatus {
    PENDING_REVIEW,
    APPROVED,
    DISCARDED
}
