package ec.rehabelite.auth;

/**
 * Published inside the transaction that deactivates an account (TEC-17), of any role. Listeners run synchronously,
 * in the same transaction: appointments cancels the future scheduled appointments of a deactivated physiotherapist.
 * Never published when the account was already inactive.
 */
public record AccountDeactivated(Long userId, Role role) {
}
