package ec.rehabelite.clinicalrecords;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * Whether patients already have a clinical record (MEJ-07): "Mi agenda" offers "Crear historial" on the initial
 * assessment of a patient without one, so the physiotherapist of that first appointment opens the record and becomes
 * its responsible (HU-07). No clinical content, only the ids.
 */
public interface ClinicalRecordLookup {

    /** The patients among the ids that have a clinical record, in one statement; none for an empty collection. */
    Set<Long> patientsWithRecord(Collection<Long> patientIds);

    /**
     * The ACTIVE treatment of each patient among the ids that has one (MEJ-08: "Mi agenda" opens its assessment with
     * one click), in one statement; only the ids.
     */
    Map<Long, Long> activeTreatments(Collection<Long> patientIds);

}
