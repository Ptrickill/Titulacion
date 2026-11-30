package ec.rehabelite.clinicalrecords;

import java.util.Optional;
import java.util.Set;

/**
 * Public API of the contraindications of a patient (MEJ-08), for MEJ-12: before booking an equipment, the equipment
 * module warns about the contraindications recorded as Yes. It does not audit: the caller audits the clinical read.
 */
public interface PatientContraindications {

    /** The contraindications answered Yes, with the clinical record they belong to. */
    record PatientContraindicationView(Long clinicalRecordId, Set<Contraindication> contraindications) {
    }

    /** The contraindications of the patient, or empty when the patient has no clinical record. */
    Optional<PatientContraindicationView> of(Long patientId);

}
