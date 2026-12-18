package ec.rehabelite.sessions;

import ec.rehabelite.clinicalrecords.PainZone;
import java.time.LocalDate;
import java.util.List;

/**
 * The pain map recorded in a therapy session (MEJ-09): the session it belongs to and its painful zones, in the order of
 * the catalog. No zones means the physiotherapist recorded that nothing hurts. Carries no clinical notes.
 */
public record SessionPainMap(Long sessionId, int sequenceNumber, LocalDate sessionDate, List<PainZone> zones) {

    public SessionPainMap {
        zones = List.copyOf(zones);
    }

    @Override
    public String toString() {
        return "SessionPainMap[sequenceNumber=" + sequenceNumber + ", zones=" + zones.size() + "]";
    }

}
