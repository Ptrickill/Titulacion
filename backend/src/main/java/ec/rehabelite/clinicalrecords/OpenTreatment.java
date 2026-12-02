package ec.rehabelite.clinicalrecords;

/**
 * The open treatment of a patient (MEJ-13): the one ACTIVE or IN_ASSESSMENT, a record has at most one. Only ids and
 * whether it is still being assessed, no clinical content.
 *
 * @param treatmentId   the treatment
 * @param inAssessment  it is still IN_ASSESSMENT: no sessions until its assessment is completed
 * @param responsibleId the user id of its current responsible physiotherapist, or null if it has none
 */
public record OpenTreatment(Long treatmentId, boolean inAssessment, Long responsibleId) {
}
