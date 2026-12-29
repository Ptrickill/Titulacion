package ec.rehabelite.auth.application;

import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * MEJ-20: checks the current password of an account in its own transaction, so a wrong password counts as a failed
 * login attempt (and may lock the account) even though the request that asked for it then fails and rolls back. The
 * account is locked, so simultaneous wrong passwords are all counted (RHE-61). Callers must not hold a lock on it yet.
 */
@Component
@RequiredArgsConstructor
class PasswordCheckAttempts {

    private static final Logger log = LoggerFactory.getLogger(PasswordCheckAttempts.class);

    /** The outcome of a check of the current password. */
    enum Outcome { MATCHES, WRONG, LOCKED }

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome check(Long userId, String password) {
        Instant now = clock.instant();
        User user = userRepository.findByIdForUpdate(userId).orElseThrow();
        if (user.isLocked(now)) {
            log.info("Password check rejected: locked account userId={}", userId);
            return Outcome.LOCKED;
        }
        if (matches(password, user.getPasswordHash())) {
            return Outcome.MATCHES;
        }
        user.registerFailedAttempt(now);
        log.info("Password check failed userId={} failedAttempts={}", userId, user.getFailedAttempts());
        return user.isLocked(now) ? Outcome.LOCKED : Outcome.WRONG;
    }

    private boolean matches(String password, String passwordHash) {
        if (passwordHash == null) {
            return false;
        }
        try {
            return passwordEncoder.matches(password, passwordHash);
        } catch (IllegalArgumentException ex) {
            // BCrypt rejects passwords longer than 72 bytes: such a password can never be valid
            return false;
        }
    }

}
