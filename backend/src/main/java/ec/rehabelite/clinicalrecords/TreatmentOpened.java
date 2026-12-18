package ec.rehabelite.clinicalrecords;

/**
 * Event published in the same transaction when a treatment is opened (MEJ-13): with the first treatment of a new
 * clinical record or a new one on an existing record. From then on the responsible of the treatment is the patient's
 * specialist, so {@code appointments} listens to it synchronously and removes the assigned specialist; this module
 * never depends on {@code appointments}.
 *
 * @param patientId     the patient of the treatment
 * @param treatmentId   the new treatment, IN_ASSESSMENT
 * @param responsibleId the physiotherapist who opened it, its current responsible
 */
public record TreatmentOpened(Long patientId, Long treatmentId, Long responsibleId) {
}
