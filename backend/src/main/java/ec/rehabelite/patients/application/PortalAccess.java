package ec.rehabelite.patients.application;

/**
 * MEJ-22 (D151): what the page of the consent link can do with the patient's portal access. Never carries the email.
 */
public enum PortalAccess {

    /** No account and nobody else uses the email: the page creates it with the password. */
    CAN_CREATE,
    /** An account created before and still pending activation (D157): the page activates it with the password. */
    CAN_ACTIVATE,
    /** The patient already logs in to its portal. */
    ALREADY_ACTIVE,
    /** The account is deactivated: the reception reactivates it. */
    INACTIVE,
    /** Another account uses the email, e.g. a relative who shares it (D153). */
    EMAIL_TAKEN;

    /** Whether the page can still give the patient its portal access. */
    public boolean available() {
        return this == CAN_CREATE || this == CAN_ACTIVATE;
    }

}
