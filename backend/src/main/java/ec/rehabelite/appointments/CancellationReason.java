package ec.rehabelite.appointments;

/**
 * Why the system cancelled an appointment (TEC-17). A cancellation made by the reception has no reason.
 */
public enum CancellationReason {

    /** The physiotherapist's account was deactivated. */
    PHYSIOTHERAPIST_INACTIVE,

    /** The patient's DATA_PROCESSING consent was revoked. */
    CONSENT_REVOKED,

    /** The patient's erasure request was accepted: the patient is blocked. */
    PATIENT_BLOCKED

}
