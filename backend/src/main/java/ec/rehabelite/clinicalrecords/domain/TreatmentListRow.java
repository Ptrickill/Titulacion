package ec.rehabelite.clinicalrecords.domain;

import java.time.LocalDate;

/**
 * A treatment as the operations reports list it (HU-14): read with a JPQL constructor expression, so the clinical
 * content of the treatment (complaint, illness, goal...) is never loaded.
 *
 * @param responsibleId user id of the current responsible physiotherapist; null if the treatment has none
 * @param diagnosisCode null in a treatment abandoned during its assessment (MEJ-13), as the EVA and the sessions
 */
public record TreatmentListRow(Long id, Long patientId, TreatmentStatus status, LocalDate startDate,
        Short initialPainScore, Integer plannedSessions, String diagnosisCode, String diagnosisDescription,
        Long responsibleId) {
}
