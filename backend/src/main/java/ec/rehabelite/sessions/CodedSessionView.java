package ec.rehabelite.sessions;

import java.time.LocalDate;
import java.util.List;

/**
 * A therapy session as coded data only (HU-16, D98), for an AI summary: when it was, whether it took place, the pain
 * reported, its SOAP details from the catalogs and the types of equipment used. It never carries a free text the
 * physiotherapist wrote (activities, notes, instructions, session type), the clinical observations nor the progress
 * status, nor who registered it.
 *
 * @param sequenceNumber sequence number of the session in its treatment
 * @param status         value of therapy_sessions.status: COMPLETED, RESCHEDULED or NO_SHOW
 * @param completed      whether the session took place (status COMPLETED)
 * @param painScore      EVA, 0 to 10
 * @param details        the SOAP details as label and text, only the recorded ones, e.g. "Tolerancia" and "Buena"
 */
public record CodedSessionView(int sequenceNumber, LocalDate sessionDate, String status, boolean completed,
        int painScore, List<CodedDetail> details) {

    public CodedSessionView {
        details = List.copyOf(details);
    }

    /** A SOAP detail from the catalogs, e.g. "Intervenciones" and "Terapia manual (15 min)". */
    public record CodedDetail(String label, String text) {
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "CodedSessionView[sequenceNumber=" + sequenceNumber + "]";
    }

}
