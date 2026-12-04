package ec.rehabelite.clinicalrecords;

import ec.rehabelite.shared.domain.EquipmentType;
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
     * The open treatment (ACTIVE or, since MEJ-13, IN_ASSESSMENT) of each patient among the ids that has one, with its
     * current responsible (MEJ-08: "Mi agenda" opens its assessment with one click; MEJ-13: the specialist of the
     * registry and the suggested one of a follow-up), in one statement; only ids.
     */
    Map<Long, OpenTreatment> openTreatments(Collection<Long> patientIds);

    /**
     * MEJ-12: the types of equipment that the interventions planned for the patient's open treatment need, in the
     * order of the catalog, so the reservation of an appointment suggests them; one statement, empty without a plan.
     * It does not audit: the caller audits the clinical read.
     */
    Set<EquipmentType> plannedEquipmentTypes(Long patientId);

}
