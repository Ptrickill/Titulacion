package ec.rehabelite.clinicalrecords;

import java.time.LocalDate;
import java.util.List;

/**
 * The pain map recorded in the initial assessment of a treatment (MEJ-09): the day of the assessment and its painful
 * zones, in the order of the catalog. No zones means the physiotherapist recorded that nothing hurts.
 */
public record RecordedPainMap(LocalDate assessedOn, List<PainZone> zones) {

    public RecordedPainMap {
        zones = List.copyOf(zones);
    }

    @Override
    public String toString() {
        return "RecordedPainMap[zones=" + zones.size() + "]";
    }

}
