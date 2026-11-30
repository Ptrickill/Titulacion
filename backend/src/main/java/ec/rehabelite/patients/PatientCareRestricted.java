package ec.rehabelite.patients;

/**
 * Published inside the transaction in which a patient stops being allowed to receive care (TEC-17): the reception
 * revokes its DATA_PROCESSING consent, or the operations director accepts its erasure request. Listeners run
 * synchronously, in the same transaction: appointments cancels the patient's future scheduled appointments. The
 * erasure publishes PATIENT_BLOCKED before revoking the consents, so the reason is the erasure and not the revocation.
 */
public record PatientCareRestricted(Long patientId, CareRestriction restriction) {
}
