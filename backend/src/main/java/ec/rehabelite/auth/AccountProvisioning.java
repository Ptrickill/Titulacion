package ec.rehabelite.auth;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Public API of the auth module for the people registry (MEJ-02): accounts are created only for a registered person
 * (a staff record or a patient), with the email and the name of that record, never typed by hand. Every method runs
 * in the caller's transaction, so a failure rolls back the person's changes too. The auth module never depends on
 * its callers.
 */
public interface AccountProvisioning {

    /**
     * Creates an account pending activation, without a password, and audits CREATE User. The activation email is
     * not sent yet: the caller links the account to its person and then calls {@link #sendInvitation(Long)}, last.
     *
     * @param fullName "first names last names" of the person's record (MEJ-02: always derived, never typed)
     * @return the id of the new account
     * @throws ec.rehabelite.shared.domain.ConflictException if an account already uses the email, as its email or as
     *         a pending new email
     */
    Long create(String email, String fullName, Role role);

    /**
     * MEJ-22 (D150): creates a PATIENT account already activated, with the password its owner just chose on the
     * public consent page, and its email verified (the owner opened the link sent to it). No email leaves. Audited as
     * CREATE User and ACTIVATION User, both attributed to the new account itself (the owner has no session). Never
     * logs nor audits the email or the password.
     *
     * @param role only {@link Role#PATIENT}: a staff account accepts its terms when it activates (D159)
     * @return the id of the new account
     * @throws ec.rehabelite.shared.domain.ConflictException if an account already uses the email, also when another
     *         one takes it at the same time
     * @throws IllegalArgumentException for a staff role
     */
    Long createActivated(String email, String fullName, Role role, String password);

    /**
     * MEJ-22 (D157): activates an account still pending activation with the password its owner chose on the public
     * consent page; the activation links sent before stop working. Audited as ACTIVATION User, attributed to the
     * account itself.
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the account is deactivated or already activated
     */
    void activatePending(Long userId, String password);

    /**
     * Emails the activation link of a new account and audits INVITATION_SENT User.
     *
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the email cannot be sent; the caller's
     *         transaction then rolls back, so nothing is created
     */
    void sendInvitation(Long userId);

    /** Keeps {@code users.full_name} equal to the person's names; nothing happens when it is already the same. */
    void rename(Long userId, String fullName);

    /**
     * Changes the email of an account after its person's email was edited, and audits EMAIL_CHANGE User without
     * either address:
     * <ul>
     * <li>pending activation: the account takes the new email and a new activation link is sent to it;</li>
     * <li>activated: the new email waits for confirmation through a link sent to it, the account keeps logging in
     * with the previous one meanwhile, and a notice without a link goes to the previous address (after the commit;
     * if the notice fails, the change goes ahead);</li>
     * <li>the same email it already has: a pending change, if any, is cancelled.</li>
     * </ul>
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the account is deactivated
     * @throws ec.rehabelite.shared.domain.ConflictException if another account uses the email
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the link cannot be sent
     */
    void changeEmail(Long userId, String newEmail);

    /**
     * MEJ-20: checks the current password of the account before its own person changes its email, so that an open
     * session somebody else uses cannot take the account. A wrong password counts as a failed login attempt (the
     * account is locked for 15 minutes after 5), and that count is kept even though the caller's transaction rolls
     * back. Never logs nor audits the password.
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the password is missing or wrong, or the account is
     *         locked
     */
    void verifyPassword(Long userId, String password);

    /**
     * Deactivates the account, e.g. a portal account whose patient revoked the consent to process the data (MEJ-06),
     * and audits STATUS_CHANGE User. Its tokens stop working at once. Nothing happens when it is already inactive.
     */
    void deactivate(Long userId);

    /**
     * Accepted erasure request (MEJ-06): deactivates the account, replaces its email with the given placeholder,
     * drops a pending email change and every unused link, and closes its sessions. Audited as ANONYMIZATION User,
     * without either address. Irreversible.
     */
    void anonymize(Long userId, String placeholderEmail);

    Optional<AccountSummary> summary(Long userId);

    /** The accounts among the ids, in one statement; none for an empty collection. */
    Map<Long, AccountSummary> summaries(Collection<Long> userIds);

    /** Accounts that use the email as their email or as a pending new email (MEJ-02 uniqueness). */
    List<AccountSummary> accountsUsingEmail(String email);

    /** Ids of every account with the role, e.g. to filter the people registry by role. */
    List<Long> idsWithRole(Role role);

    /** Ids of every account with the status, to filter the people registry by the status of the account. */
    List<Long> idsWithStatus(AccountStatus status);

    /** The indicators of the people registry, in one statement. */
    AccountStatistics statistics();

}
