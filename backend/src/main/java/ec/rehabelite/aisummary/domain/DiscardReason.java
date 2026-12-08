package ec.rehabelite.aisummary.domain;

/**
 * Values of ai_summaries.discard_reason (V21, used by HU-17): why a pending summary was discarded. A coded reason,
 * never a free text, so it needs no encryption.
 */
public enum DiscardReason {
    /** Newer sessions make it outdated. */
    OUTDATED,
    /** It does not reflect the recorded data. */
    INACCURATE,
    /** Its author can no longer review it (account deactivated or treatment reassigned). */
    AUTHOR_UNAVAILABLE
}
