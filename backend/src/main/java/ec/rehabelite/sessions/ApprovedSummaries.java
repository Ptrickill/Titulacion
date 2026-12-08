package ec.rehabelite.sessions;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The AI summaries a physiotherapist approved (HU-17, D110): only they are part of the clinical record, so the export
 * of the record (MEJ-06, in this module) writes them with each treatment. Declared here and implemented by the
 * aisummary module (as {@code TreatmentSessionFacts} is declared by clinicalrecords and implemented by sessions):
 * aisummary depends on sessions, never the other way round, and nobody depends on aisummary. Pending and discarded
 * summaries are never given.
 */
public interface ApprovedSummaries {

    /**
     * The approved summaries of each of the treatments, the oldest approval first; a treatment without any is not a
     * key. One statement. Not audited here: the caller audits its read.
     */
    Map<Long, List<ApprovedSummary>> approvedOf(Collection<Long> treatmentIds);

}
