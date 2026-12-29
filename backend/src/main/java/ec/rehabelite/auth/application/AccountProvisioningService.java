package ec.rehabelite.auth.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountDeactivated;
import ec.rehabelite.auth.AccountProvisioning;
import ec.rehabelite.auth.AccountStatistics;
import ec.rehabelite.auth.AccountStatus;
import ec.rehabelite.auth.AccountSummary;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.domain.AccountTokenPurpose;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.EmailAddress;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AccountProvisioning} for the people registry (MEJ-02). Never logs nor audits an email address. */
@Service
@RequiredArgsConstructor
@Transactional
class AccountProvisioningService implements AccountProvisioning {

    static final String AUDITED_ENTITY = "User";
    static final String EMAIL_IN_USE = "Ya existe una cuenta con ese correo electrónico.";
    static final String INACTIVE_EMAIL_CHANGE =
            "La cuenta de esta persona está desactivada. Reactívela antes de cambiar el correo.";
    // MEJ-20: messages of the current-password check (the names avoid the word, a false positive of Sonar S2068)
    static final String CURRENT_CREDENTIAL_MISSING = "Escriba su contraseña actual para cambiar el correo.";
    static final String CURRENT_CREDENTIAL_WRONG = "La contraseña actual no es correcta.";
    static final String LOCKED_ACCOUNT =
            "Demasiados intentos con una contraseña equivocada: la cuenta quedó bloqueada 15 minutos.";
    // MEJ-22: a pending portal account activated from the consent link
    static final String NOT_PENDING = "La cuenta ya está activada o desactivada: ya no se puede activar con este enlace.";

    private static final Logger log = LoggerFactory.getLogger(AccountProvisioningService.class);

    private final UserRepository userRepository;
    private final AccountTokenService tokenService;
    private final AccountLinkSender linkSender;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;
    private final PasswordCheckAttempts passwordChecks;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Override
    public void verifyPassword(Long userId, String password) {
        if (password == null || password.isEmpty()) {
            throw new BusinessRuleException(CURRENT_CREDENTIAL_MISSING);
        }
        switch (passwordChecks.check(userId, password)) {
            case MATCHES -> log.info("Current password confirmed userId={}", userId);
            case WRONG -> throw new BusinessRuleException(CURRENT_CREDENTIAL_WRONG);
            case LOCKED -> throw new BusinessRuleException(LOCKED_ACCOUNT);
        }
    }

    @Override
    public Long create(String email, String fullName, Role role) {
        String normalized = EmailAddress.normalize(email);
        if (!userRepository.findByEmailOrPendingEmail(normalized, normalized).isEmpty()) {
            throw new ConflictException(EMAIL_IN_USE, Map.of());
        }
        Long createdBy = currentUserProvider.currentUserId().orElse(null);
        User user = userRepository.save(User.invite(normalized, fullName, role, createdBy, clock.instant()));
        auditLogService.record(AuditAction.CREATE, AUDITED_ENTITY, user.getId());
        log.info("User account created pending activation userId={} role={} createdBy={}", user.getId(), role,
                createdBy);
        return user.getId();
    }

    @Override
    public Long createActivated(String email, String fullName, Role role, String password) {
        if (role != Role.PATIENT) {
            throw new IllegalArgumentException("Only a patient account is created already activated");
        }
        String normalized = EmailAddress.normalize(email);
        if (!userRepository.findByEmailOrPendingEmail(normalized, normalized).isEmpty()) {
            throw new ConflictException(EMAIL_IN_USE, Map.of());
        }
        Instant now = clock.instant();
        User user;
        try {
            // uq_users_email: another patient sharing the email may create its account at the same time (D153)
            user = userRepository.saveAndFlush(User.create(normalized, passwordEncoder.encode(password), fullName,
                    role, null, now));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(EMAIL_IN_USE, Map.of());
        }
        auditLogService.recordFor(user.getId(), AuditAction.CREATE, AUDITED_ENTITY, user.getId());
        auditLogService.recordFor(user.getId(), AuditAction.ACTIVATION, AUDITED_ENTITY, user.getId());
        log.info("Portal account created activated from the consent link userId={}", user.getId());
        return user.getId();
    }

    @Override
    public void activatePending(Long userId, String password) {
        User user = find(userId);
        if (!user.isActive() || !user.isPendingActivation()) {
            throw new BusinessRuleException(NOT_PENDING);
        }
        Instant now = clock.instant();
        user.completeActivation(passwordEncoder.encode(password), now);
        tokenService.revoke(user.getId(), AccountTokenPurpose.ACTIVATION, now);
        auditLogService.recordFor(user.getId(), AuditAction.ACTIVATION, AUDITED_ENTITY, user.getId());
        log.info("Pending account activated from the consent link userId={}", user.getId());
    }

    @Override
    public void sendInvitation(Long userId) {
        User user = find(userId);
        linkSender.sendActivation(user, clock.instant());
        auditLogService.record(AuditAction.INVITATION_SENT, AUDITED_ENTITY, user.getId());
        log.info("Activation link sent userId={}", user.getId());
    }

    @Override
    public void rename(Long userId, String fullName) {
        User user = find(userId);
        if (user.rename(fullName, currentUserProvider.currentUserId().orElse(null), clock.instant())) {
            log.info("Account name synchronized with its person userId={}", user.getId());
        }
    }

    @Override
    public void changeEmail(Long userId, String newEmail) {
        User user = find(userId);
        // Every account has an email: its person cannot remove it (MEJ-16), so a null one is a programming error
        String email = Objects.requireNonNull(EmailAddress.normalize(newEmail), "An account always has an email");
        Long changedBy = currentUserProvider.currentUserId().orElse(null);
        Instant now = clock.instant();

        if (email.equals(user.getEmail())) {
            if (user.getPendingEmail() != null) {
                user.cancelEmailChange(changedBy, now);
                tokenService.revoke(user.getId(), AccountTokenPurpose.EMAIL_CHANGE, now);
                auditLogService.record(AuditAction.EMAIL_CHANGE, AUDITED_ENTITY, user.getId());
                log.info("Pending email change cancelled userId={} changedBy={}", user.getId(), changedBy);
            }
            return;
        }
        if (email.equals(user.getPendingEmail())) {
            return;
        }
        if (!user.isActive()) {
            throw new BusinessRuleException(INACTIVE_EMAIL_CHANGE);
        }
        boolean takenByAnother = userRepository.findByEmailOrPendingEmail(email, email).stream()
                .anyMatch(other -> !other.getId().equals(user.getId()));
        if (takenByAnother) {
            throw new ConflictException(EMAIL_IN_USE, Map.of());
        }

        auditLogService.record(AuditAction.EMAIL_CHANGE, AUDITED_ENTITY, user.getId());
        if (user.isPendingActivation()) {
            user.changeEmailBeforeActivation(email, changedBy, now);
            linkSender.sendActivation(user, now);
            log.info("Email of a pending account changed and activation link resent userId={} changedBy={}",
                    user.getId(), changedBy);
            return;
        }
        String previousEmail = user.getEmail();
        user.requestEmailChange(email, changedBy, now);
        linkSender.sendEmailChange(user, now);
        linkSender.sendEmailChangeNoticeAfterCommit(user.getId(), user.getFullName(), previousEmail);
        log.info("Email change requested, waiting for confirmation userId={} changedBy={}", user.getId(), changedBy);
    }

    @Override
    public void deactivate(Long userId) {
        User user = find(userId);
        if (!user.isActive()) {
            return;
        }
        Long changedBy = currentUserProvider.currentUserId().orElse(null);
        user.deactivate(changedBy, clock.instant());
        auditLogService.record(AuditAction.STATUS_CHANGE, AUDITED_ENTITY, user.getId());
        events.publishEvent(new AccountDeactivated(user.getId(), user.getRole()));
        log.info("Account deactivated by its person's module userId={} changedBy={}", user.getId(), changedBy);
    }

    @Override
    public void anonymize(Long userId, String placeholderEmail) {
        User user = find(userId);
        Long changedBy = currentUserProvider.currentUserId().orElse(null);
        Instant now = clock.instant();
        boolean wasActive = user.isActive();
        user.anonymize(placeholderEmail, changedBy, now);
        if (wasActive) {
            events.publishEvent(new AccountDeactivated(user.getId(), user.getRole()));
        }
        for (AccountTokenPurpose purpose : AccountTokenPurpose.values()) {
            tokenService.revoke(user.getId(), purpose, now);
        }
        auditLogService.record(AuditAction.ANONYMIZATION, AUDITED_ENTITY, user.getId());
        log.info("Account anonymized userId={} changedBy={}", user.getId(), changedBy);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountSummary> summary(Long userId) {
        return userId == null ? Optional.empty() : userRepository.findById(userId).map(User::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, AccountSummary> summaries(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .map(User::summary)
                .collect(Collectors.toMap(AccountSummary::userId, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AccountSummary> accountsUsingEmail(String email) {
        String normalized = EmailAddress.normalize(email);
        return userRepository.findByEmailOrPendingEmail(normalized, normalized).stream().map(User::summary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> idsWithRole(Role role) {
        return userRepository.findIdsByRole(role);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> idsWithStatus(AccountStatus status) {
        return userRepository.findIdsByStatus(status.name());
    }

    @Override
    @Transactional(readOnly = true)
    public AccountStatistics statistics() {
        return new AccountStatistics(userRepository.countByRole().stream()
                .collect(Collectors.toMap(UserRepository.RoleCount::getRole, count -> new AccountStatistics
                        .RoleAccounts(count.getAccounts(), count.getActive(), count.getPending()))));
    }

    private User find(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(UserManagementService.USER_NOT_FOUND));
    }

}
