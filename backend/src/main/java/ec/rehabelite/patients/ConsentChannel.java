package ec.rehabelite.patients;

/** How a consent was given or revoked (MEJ-06, MEJ-16). */
public enum ConsentChannel {
    /**
     * Signed on paper at the reception, which records it. Since MEJ-16 only for a patient without email, with its
     * reason; also how the reception records the revocation of such a patient.
     */
    PHYSICAL_SIGNATURE,
    /** Accepted or revoked by the patient in the portal. */
    PORTAL,
    /** MEJ-16: accepted at the reception desk with the one-time code emailed to the patient. */
    EMAIL_CODE,
    /** MEJ-16: accepted from the link emailed to the patient. */
    EMAIL_LINK,
    /** Revoked by an accepted erasure request; never a way to give a consent. */
    ERASURE
}
