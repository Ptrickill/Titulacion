package ec.rehabelite.patients;

/** Why a patient can no longer receive care (TEC-17); see {@link PatientCareRestricted}. */
public enum CareRestriction {

    /** The DATA_PROCESSING consent was revoked. */
    CONSENT_REVOKED,

    /** The erasure request was accepted: the patient is blocked. */
    PATIENT_BLOCKED

}
