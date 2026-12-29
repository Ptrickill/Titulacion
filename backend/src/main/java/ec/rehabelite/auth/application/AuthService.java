package ec.rehabelite.auth.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.EmailAddress;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Login use case: checks the credentials, applies the lockout policy and issues the access token.
 */
@Service
public class AuthService {

    static final String AUDITED_ENTITY = "User";

    /** The comparison is repeated only if the password or the email changes during the login. */
    private static final int MAX_COMPARISONS = 3;

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokenService;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    /** Compared when the email is unknown, so the response time does not reveal whether an account exists. */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtTokenService tokenService,
            AuditLogService auditLogService, TransactionTemplate transactionTemplate, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.auditLogService = auditLogService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * The password is compared first, without a lock, because BCrypt is slow on purpose. The account is then locked and
     * the login decided with what the locked row says (RHE-61): simultaneous attempts on one account go one after
     * another, so every wrong password is counted, and two right ones both succeed. If the password or the email changed
     * in between, the comparison is repeated. An unknown email goes through the same steps, so the response time does not
     * reveal whether an account exists.
     *
     * @throws InvalidCredentialsException for an unknown email, a wrong password, or a locked, inactive or pending
     *         (MEJ-01) account; the failed attempt is already committed
     */
    public LoginResult login(String email, String password) {
        String normalizedEmail = EmailAddress.normalize(email);
        for (int comparison = 0; comparison < MAX_COMPARISONS; comparison++) {
            String comparedHash = userRepository.findPasswordHash(normalizedEmail).orElse(null);
            boolean passwordMatches = passwordMatches(password, comparedHash);
            Decision decision = transactionTemplate.execute(
                    status -> decide(normalizedEmail, comparedHash, passwordMatches));
            if (decision.result() != null) {
                return decision.result();
            }
            if (!decision.outdated()) {
                throw new InvalidCredentialsException();
            }
        }
        log.warn("Login rejected: the account kept changing during the login");
        throw new InvalidCredentialsException();
    }

    /** A login with its result, a rejection, or a comparison made with a password that is no longer the account's. */
    private record Decision(LoginResult result, boolean outdated) {

        static final Decision REJECTED = new Decision(null, false);
        static final Decision COMPARE_AGAIN = new Decision(null, true);

    }

    /** Locks the account before anything is written, the audit entry included, whose user is the account itself. */
    private Decision decide(String email, String comparedHash, boolean passwordMatches) {
        Instant now = clock.instant();
        Optional<User> found = userRepository.findByEmailForUpdate(email);
        if (!Objects.equals(comparedHash, found.map(User::getPasswordHash).orElse(null))) {
            return Decision.COMPARE_AGAIN;
        }
        if (found.isEmpty()) {
            log.info("Login rejected: unknown account");
            return Decision.REJECTED;
        }
        User user = found.get();
        if (!user.isActive()) {
            log.info("Login rejected: inactive account userId={}", user.getId());
            return Decision.REJECTED;
        }
        if (user.isPendingActivation()) {
            log.info("Login rejected: account pending activation userId={}", user.getId());
            return Decision.REJECTED;
        }
        if (user.isLocked(now)) {
            log.info("Login rejected: locked account userId={}", user.getId());
            return Decision.REJECTED;
        }
        if (!passwordMatches) {
            user.registerFailedAttempt(now);
            if (user.isLocked(now)) {
                log.warn("Account locked after {} failed attempts userId={}", User.MAX_FAILED_ATTEMPTS, user.getId());
            } else {
                log.info("Login rejected: wrong password userId={} failedAttempts={}", user.getId(),
                        user.getFailedAttempts());
            }
            return Decision.REJECTED;
        }

        user.registerSuccessfulLogin(now);
        auditLogService.recordFor(user.getId(), AuditAction.LOGIN, AUDITED_ENTITY, user.getId());
        log.info("Login succeeded userId={}", user.getId());
        return new Decision(tokenService.issue(user, now), false);
    }

    /** An unknown account and a pending one have no hash: the dummy one is compared, so the timing is the same. */
    private boolean passwordMatches(String rawPassword, String passwordHash) {
        if (passwordHash == null) {
            passwordEncoder.matches(rawPassword, dummyPasswordHash);
            return false;
        }
        try {
            return passwordEncoder.matches(rawPassword, passwordHash);
        } catch (IllegalArgumentException ex) {
            // BCrypt rejects passwords longer than 72 bytes: such a password can never be valid
            return false;
        }
    }

}
