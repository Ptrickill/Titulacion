package ec.rehabelite.auth;

/**
 * The email that asks a patient for its consents (MEJ-16), with the one-time code to type at the reception desk and
 * the link to accept from the email. It is an account email (essential, {@code MailCategory.ACCOUNT}): it leaves
 * whatever the patient's consent to email communications. {@code patients} writes the request; {@code auth} owns the
 * mail transport. Runs in the caller's thread: a delivery failure is thrown, so the caller's transaction rolls back.
 */
public interface ConsentCodeMail {

    /**
     * Sends the code and the link. Neither is ever logged.
     *
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the email could not be sent
     */
    void send(ConsentCodeEmail email);

    /**
     * What the email says.
     *
     * @param to the patient's email
     * @param recipientName who the email greets: the patient or, for a patient under 15, its legal representative
     * @param patientFirstName the first names of the patient, named when the representative is greeted
     * @param forRepresentative the representative gives the consent for a patient under 15 (LOPDP art. 21)
     * @param code the 6 digits to type at the reception desk
     * @param linkToken the token of the link to accept from the email
     */
    record ConsentCodeEmail(String to, String recipientName, String patientFirstName, boolean forRepresentative,
            String code, String linkToken) {

        /** Never print the address, the names, the code or the token, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "ConsentCodeEmail[...]";
        }

    }

}
