package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountProvisioning;
import ec.rehabelite.auth.AccountSummary;
import ec.rehabelite.auth.ConsentCodeMail;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.Role;
import ec.rehabelite.patients.ConsentChannel;
import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.LegalText;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.domain.ConsentRequest;
import ec.rehabelite.patients.domain.ConsentRequestRepository;
import ec.rehabelite.patients.domain.ConsentSecrets;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The consents the patient gives itself (MEJ-16): the reception sends a request to the patient's email, with a code
 * of 6 digits to type at the reception desk and a link to accept from the email, and the patient accepts with either.
 * Registering a patient with an email sends one. The email is an account email (essential): it leaves whatever the
 * consent to email communications. Only the hashes of the code and of the link are stored, and neither ever reaches the
 * logs or the audit.
 *
 * <p>MEJ-22: it is the only email of the registration (D148). From the link, the patient also creates the password of
 * its portal account, in the same transaction as its consents (D150); accepting with the code spends only the code
 * while the patient can still get its portal, so the link keeps working to create the password from home (D152). Every
 * change of a request locks its patient first and the request after it, so the code and the link used at the same
 * time never wait on each other.
 */
@Service
@RequiredArgsConstructor
public class ConsentRequestService {

    static final String AUDITED_ENTITY = "ConsentRequest";
    static final String NO_EMAIL = "El paciente no tiene correo: registre la firma física del consentimiento con su "
            + "motivo.";
    static final String NOTHING_TO_ACCEPT = "El paciente ya tiene vigentes sus consentimientos.";
    static final String TOO_MANY_SENDS = "Ya se enviaron %d códigos en la última hora. Espere unos minutos antes de "
            + "pedir otro.";
    static final String CODE_NOT_VALID = "El código venció o ya no es válido. Envíe uno nuevo.";
    static final String WRONG_CODE = "El código no es correcto. Le quedan %d intentos.";
    static final String WRONG_CODE_ONE_LEFT = "El código no es correcto. Le queda 1 intento.";
    static final String WRONG_CODE_NONE_LEFT = "El código no es correcto y ya no quedan intentos. Envíe uno nuevo.";
    static final String CHOOSE_ONE = "Elija al menos un consentimiento para aceptar.";
    static final String DATA_PROCESSING_FIRST = "Para aceptar las comunicaciones por correo, el paciente debe aceptar "
            + "también el tratamiento de sus datos.";
    /** The same answer for a link that never existed, was used, replaced or expired, or an address over its limit. */
    static final String INVALID_LINK = "El enlace no es válido o ya venció. Pida uno nuevo en la recepción de la "
            + "clínica.";
    static final String LINK_OUTDATED_TEXT = "El texto del consentimiento cambió. Vuelva a abrir el enlace para leer "
            + "el vigente.";
    // MEJ-22: the password of the portal account chosen on the page of the link (the names avoid the word, a false
    // positive of Sonar S2068)
    static final String CREDENTIAL_PAIR = "Escriba la contraseña y su confirmación, o acepte sin crear su acceso al "
            + "portal.";
    static final String CONFIRMATION_MISMATCH = "La confirmación no coincide con la contraseña.";
    static final String CREDENTIAL_TOO_LONG = "La contraseña no puede superar los 72 bytes.";
    static final String PORTAL_NEEDS_CONSENT = "Acepte el consentimiento para el tratamiento de sus datos para crear "
            + "su acceso al portal.";
    static final String PORTAL_ALREADY_ACTIVE = "Ya tiene acceso al portal del paciente: ingrese con su correo y su "
            + "contraseña.";
    static final String PORTAL_INACTIVE = "Su acceso al portal está desactivado. Pida a la recepción de la clínica "
            + "que lo reactive.";
    static final String PORTAL_EMAIL_TAKEN = "Este correo ya tiene acceso al portal con otra cuenta. Acepte sin crear "
            + "su acceso o pida ayuda en la recepción de la clínica.";

    /** BCrypt ignores anything beyond 72 bytes; the account module rejects it too. */
    private static final int MAX_CREDENTIAL_BYTES = 72;

    private static final Logger log = LoggerFactory.getLogger(ConsentRequestService.class);

    private final ConsentRequestRepository requestRepository;
    private final PatientRepository patientRepository;
    private final ConsentService consentService;
    private final ConsentCodeAttempts codeAttempts;
    private final InvalidLinkAttempts invalidLinks;
    private final ConsentCodeMail mail;
    private final AccountProvisioning accounts;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final AppProperties properties;
    private final Clock clock;

    /**
     * The reception sends a new request to the patient's email; the open one stops working. At most
     * {@code app.consents.max-sends-per-hour} per patient and hour. Audited as CONSENT_CODE_SENT ConsentRequest. The
     * email leaves last, inside the transaction: if it fails, nothing is kept and the previous request still works.
     *
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the patient does not exist
     * @throws BusinessRuleException if the patient is blocked, has no email, needs a representative it does not have,
     *         already has its consents in force or reached the limit of requests
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the email cannot be sent
     */
    @Transactional
    public SentRequest send(Long patientId) {
        Patient patient = consentService.lockPatient(patientId);
        checkCanReceive(patient);
        if (consentService.isCurrent(patientId, ConsentType.DATA_PROCESSING)
                && consentService.isCurrent(patientId, ConsentType.EMAIL_COMMUNICATIONS)) {
            throw new BusinessRuleException(NOTHING_TO_ACCEPT);
        }
        int limit = properties.consents().maxSendsPerHour();
        Instant now = clock.instant();
        if (requestRepository.countByPatientIdAndCreatedAtAfter(patientId, now.minus(Duration.ofHours(1)))
                >= limit) {
            throw new BusinessRuleException(TOO_MANY_SENDS.formatted(limit));
        }
        return issue(patient, now);
    }

    /**
     * MEJ-16: registering a patient with an email sends its first request, in the registration's transaction: if the
     * email fails, the patient is not registered.
     */
    @Transactional
    public void sendAtRegistration(Patient patient) {
        checkCanReceive(patient);
        issue(patient, clock.instant());
    }

    /**
     * MEJ-16: the patient's email changed, or the patient was blocked: the open request, sent before, stops working.
     */
    @Transactional
    public void closeOpen(Long patientId) {
        requestRepository.closeOpen(patientId, clock.instant());
    }

    /** The open request of the patient, for the record: when its code and link expire and the attempts left. */
    @Transactional(readOnly = true)
    public Optional<SentRequest> openRequestOf(Long patientId) {
        Instant now = clock.instant();
        return requestRepository.findOpen(patientId).filter(request -> request.acceptsLink(now)).map(this::sent);
    }

    /**
     * At the reception desk, the patient types the code it received and chooses its consents. Each one is given with
     * the channel EMAIL_CODE and the request, and audited as CREATE PatientConsent. The code is spent; the request is
     * spent too unless the patient can still get its portal, then its link keeps working to create the password
     * (MEJ-22, D152). A wrong code is counted even though the answer is an error, and after
     * {@code app.consents.max-attempts} the code stops working. The patient is locked first and the request after it,
     * like {@link #acceptWithLink}.
     *
     * @param dataProcessingVersion the version in force of DATA_PROCESSING, or null to leave it as it is
     * @param emailCommunicationsVersion the version in force of EMAIL_COMMUNICATIONS, or null not to accept it
     * @throws BusinessRuleException if the code is wrong, expired or out of attempts, the patient is blocked or needs
     *         a representative, or a version is not the one in force
     * @throws InvalidRequestException if no consent is chosen
     */
    @Transactional
    public void acceptWithCode(Long patientId, String code, String dataProcessingVersion,
            String emailCommunicationsVersion) {
        Patient patient = consentService.lockPatient(patientId);
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PatientConsents.PATIENT_BLOCKED);
        }
        List<Choice> choices = choices(patient, dataProcessingVersion, emailCommunicationsVersion);
        Instant now = clock.instant();
        int maxAttempts = properties.consents().maxAttempts();
        // Read once the patient is locked: every change of a request takes that lock first. The request row is locked
        // only once the code matches, because a wrong code is counted in a transaction of its own that updates it.
        ConsentRequest open = requestRepository.findOpen(patientId)
                .filter(found -> found.acceptsCode(now, maxAttempts))
                .orElseThrow(() -> new BusinessRuleException(CODE_NOT_VALID));
        String typed = code == null ? "" : code.strip();
        if (!ConsentSecrets.looksLikeCode(typed) || !open.matchesCode(typed)) {
            int left = maxAttempts - codeAttempts.recordFailure(open.getId());
            log.info("Wrong consent code patientId={} requestId={} attemptsLeft={}", patientId, open.getId(),
                    Math.max(0, left));
            throw new BusinessRuleException(wrongCode(left));
        }
        ConsentRequest request = requestRepository.findForUpdate(open.getId())
                .filter(found -> found.acceptsCode(now, maxAttempts))
                .orElseThrow(() -> new BusinessRuleException(CODE_NOT_VALID));
        grantAll(patient, request, choices, ConsentChannel.EMAIL_CODE,
                currentUserProvider.currentUserId().orElse(null));
        if (portalAccessOf(patient).available()) {
            request.markCodeUsed(now);
            log.info("Consent code used, link kept for the portal patientId={} requestId={}", patientId,
                    request.getId());
        } else {
            request.markUsed(now);
            log.info("Consent request used patientId={} requestId={} channel={}", patientId, request.getId(),
                    ConsentChannel.EMAIL_CODE);
        }
    }

    /**
     * The public page of the link shows what it asks for: the first names of the patient, or of its legal
     * representative for a patient under 15, which consents are already in force, the texts and what it can do with
     * the portal access (MEJ-22, D151). Never the email.
     *
     * @throws InvalidRequestException with the same message for any link that does not work, or an address that tried
     *         too many of them
     */
    @Transactional(readOnly = true)
    public LinkView lookup(String token, String clientAddress) {
        ConsentRequest request = readableRequest(token, clientAddress);
        Patient patient = patientRepository.findById(request.getPatientId()).orElseThrow();
        if (patient.isBlocked()) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        boolean forRepresentative = patient.needsRepresentative(ClinicCalendar.today(clock));
        LegalRepresentative representative = patient.getRepresentative();
        String firstName = forRepresentative && representative != null
                ? representative.firstName()
                : patient.getFirstName();
        return new LinkView(firstName, patient.getFirstName(), forRepresentative,
                consentService.isCurrent(patient.getId(), ConsentType.DATA_PROCESSING),
                consentService.isCurrent(patient.getId(), ConsentType.EMAIL_COMMUNICATIONS),
                consentService.consentTexts(), request.getLinkExpiresAt(), portalAccessOf(patient));
    }

    /**
     * From the link of its email, the patient (or its representative) accepts its consents and, with a password,
     * creates its portal account, all in one transaction (MEJ-22, D150): each consent with the channel EMAIL_LINK and
     * the request, without a user, audited as CREATE PatientConsent with the client address; then the account, already
     * activated (CREATE User and ACTIVATION User) and linked to the patient (UPDATE Patient), or the pending account
     * activated (ACTIVATION User); the request is spent. Any failure keeps nothing. The password alone, with the
     * consents already given (for example with the code at the desk), only creates the account, and needs the consent
     * to process the data in force. The password is checked before the link, so a wrong one never spends it; it never
     * reaches the logs or the audit.
     *
     * @param password the password of the portal account, or null (with its confirmation) to accept without it
     * @throws InvalidRequestException with the same message for any link that does not work, or an address that tried
     *         too many of them; if no consent is chosen and there is no password; or if the password and its
     *         confirmation do not match
     * @throws BusinessRuleException if a version is not the one in force, the consent to process the data is missing
     *         for the portal, or the portal account is already active or deactivated
     * @throws ConflictException if another account uses the email, also when it takes it at the same time
     */
    @Transactional
    public void acceptWithLink(LinkAcceptance acceptance, String clientAddress) {
        String password = checkCredential(acceptance.password(), acceptance.passwordConfirmation());
        ConsentRequest request = usableRequest(acceptance.token(), clientAddress);
        Patient patient = patientRepository.findById(request.getPatientId()).orElseThrow();
        if (patient.isBlocked()) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        List<Choice> choices = password == null
                ? linkChoices(patient, acceptance)
                : portalChoices(patient, acceptance);
        grantAll(patient, request, choices, ConsentChannel.EMAIL_LINK, null);
        if (password != null) {
            openPortal(patient, password);
        }
        request.markUsed(clock.instant());
        log.info("Consent request used patientId={} requestId={} channel={} consents={} portal={}", patient.getId(),
                request.getId(), ConsentChannel.EMAIL_LINK, choices.size(), password != null);
    }

    /**
     * MEJ-22 (D151): what the link can do with the patient's portal access: its account, if it has one, or whether
     * another account uses its email.
     */
    PortalAccess portalAccessOf(Patient patient) {
        if (patient.getPortalUserId() != null) {
            return accounts.summary(patient.getPortalUserId()).map(ConsentRequestService::accessOf)
                    .orElse(PortalAccess.INACTIVE);
        }
        if (patient.getEmail() == null || !accounts.accountsUsingEmail(patient.getEmail()).isEmpty()) {
            return PortalAccess.EMAIL_TAKEN;
        }
        return PortalAccess.CAN_CREATE;
    }

    private static PortalAccess accessOf(AccountSummary account) {
        return switch (account.status()) {
            case PENDING_ACTIVATION -> PortalAccess.CAN_ACTIVATE;
            case ACTIVE -> PortalAccess.ALREADY_ACTIVE;
            case INACTIVE -> PortalAccess.INACTIVE;
        };
    }

    /** The consents of a link accepted without a password: at least one, as with the code. */
    private List<Choice> linkChoices(Patient patient, LinkAcceptance acceptance) {
        try {
            return choices(patient, acceptance.dataProcessingVersion(), acceptance.emailCommunicationsVersion());
        } catch (BusinessRuleException ex) {
            throw outdatedForTheLink(ex);
        }
    }

    /**
     * The consents of a link accepted with a password (adjustment 3 of MEJ-22): none is needed when they were already
     * given, never NOTHING_TO_ACCEPT, but the consent to process the data must be in force for the portal.
     */
    private List<Choice> portalChoices(Patient patient, LinkAcceptance acceptance) {
        String dataProcessing = blankToNull(acceptance.dataProcessingVersion());
        String email = blankToNull(acceptance.emailCommunicationsVersion());
        if (dataProcessing == null && !consentService.hasOpen(patient.getId(), ConsentType.DATA_PROCESSING)) {
            throw new BusinessRuleException(email == null ? PORTAL_NEEDS_CONSENT : DATA_PROCESSING_FIRST);
        }
        consentService.representativeLabelOf(patient);
        List<Choice> choices = new ArrayList<>();
        try {
            add(choices, patient, ConsentType.DATA_PROCESSING, dataProcessing);
            add(choices, patient, ConsentType.EMAIL_COMMUNICATIONS, email);
        } catch (BusinessRuleException ex) {
            throw outdatedForTheLink(ex);
        }
        return choices;
    }

    private static BusinessRuleException outdatedForTheLink(BusinessRuleException ex) {
        return ConsentService.OUTDATED_TEXT.equals(ex.getMessage()) ? new BusinessRuleException(LINK_OUTDATED_TEXT) : ex;
    }

    /** The portal account of the patient, created already activated or, if it was pending, activated. */
    private void openPortal(Patient patient, String password) {
        switch (portalAccessOf(patient)) {
            case CAN_CREATE -> {
                Long userId;
                try {
                    userId = accounts.createActivated(patient.getEmail(), patient.fullName(), Role.PATIENT, password);
                } catch (ConflictException ex) {
                    throw new ConflictException(PORTAL_EMAIL_TAKEN, Map.of());
                }
                patient.linkPortalAccount(userId);
                auditLogService.record(AuditAction.UPDATE, PatientRegistrationService.AUDITED_ENTITY, patient.getId());
                log.info("Portal account created from the consent link patientId={} userId={}", patient.getId(),
                        userId);
            }
            case CAN_ACTIVATE -> {
                accounts.activatePending(patient.getPortalUserId(), password);
                log.info("Pending portal account activated from the consent link patientId={} userId={}",
                        patient.getId(), patient.getPortalUserId());
            }
            case ALREADY_ACTIVE -> throw new BusinessRuleException(PORTAL_ALREADY_ACTIVE);
            case INACTIVE -> throw new BusinessRuleException(PORTAL_INACTIVE);
            case EMAIL_TAKEN -> throw new ConflictException(PORTAL_EMAIL_TAKEN, Map.of());
        }
    }

    /**
     * The password and its confirmation go together or not at all; checked before the link, so a mistake never spends
     * it. Its length and its letters and digits are checked by the request.
     *
     * @return the password, or null to accept without the portal
     */
    private static String checkCredential(String password, String confirmation) {
        boolean noPassword = password == null || password.isEmpty();
        boolean noConfirmation = confirmation == null || confirmation.isEmpty();
        if (noPassword && noConfirmation) {
            return null;
        }
        if (noPassword || noConfirmation) {
            throw new InvalidRequestException(CREDENTIAL_PAIR);
        }
        if (!password.equals(confirmation)) {
            throw new InvalidRequestException(CONFIRMATION_MISMATCH);
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_CREDENTIAL_BYTES) {
            throw new InvalidRequestException(CREDENTIAL_TOO_LONG);
        }
        return password;
    }

    /**
     * The request of a link, for a change: its patient is locked first and the request after it, read again with
     * that lock taken (adjustment 2 of MEJ-22), the same order as the acceptance with the code.
     */
    private ConsentRequest usableRequest(String token, String clientAddress) {
        if (invalidLinks.isBlocked(clientAddress)) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        Optional<String> hash = token == null || token.isBlank()
                ? Optional.empty()
                : Optional.of(ConsentSecrets.tokenHash(token.strip()));
        Optional<Long> patientId = hash.flatMap(requestRepository::findPatientIdByLinkTokenHash);
        patientId.ifPresent(consentService::lockPatient);
        Instant now = clock.instant();
        return hash.flatMap(requestRepository::findForUseByLink)
                .filter(found -> found.getPatientId().equals(patientId.orElse(null)) && found.acceptsLink(now))
                .orElseThrow(() -> {
                    invalidLinks.record(clientAddress);
                    return new InvalidRequestException(INVALID_LINK);
                });
    }

    /** The request of a link, to show what it asks for. */
    private ConsentRequest readableRequest(String token, String clientAddress) {
        if (invalidLinks.isBlocked(clientAddress)) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        Instant now = clock.instant();
        Optional<ConsentRequest> request = token == null || token.isBlank()
                ? Optional.empty()
                : requestRepository.findByLinkTokenHash(ConsentSecrets.tokenHash(token.strip()));
        return request.filter(found -> found.acceptsLink(now)).orElseThrow(() -> {
            invalidLinks.record(clientAddress);
            return new InvalidRequestException(INVALID_LINK);
        });
    }

    /**
     * The consents chosen, checked before the code is: a wrong choice never spends an attempt. A consent already in
     * force for that version is left as it is.
     */
    private List<Choice> choices(Patient patient, String dataProcessingVersion, String emailCommunicationsVersion) {
        String dataProcessing = blankToNull(dataProcessingVersion);
        String email = blankToNull(emailCommunicationsVersion);
        if (dataProcessing == null && email == null) {
            throw new InvalidRequestException(CHOOSE_ONE);
        }
        if (dataProcessing == null && !consentService.hasOpen(patient.getId(), ConsentType.DATA_PROCESSING)) {
            throw new BusinessRuleException(DATA_PROCESSING_FIRST);
        }
        consentService.representativeLabelOf(patient);
        List<Choice> choices = new ArrayList<>();
        add(choices, patient, ConsentType.DATA_PROCESSING, dataProcessing);
        add(choices, patient, ConsentType.EMAIL_COMMUNICATIONS, email);
        if (choices.isEmpty()) {
            throw new BusinessRuleException(NOTHING_TO_ACCEPT);
        }
        return choices;
    }

    private void add(List<Choice> choices, Patient patient, ConsentType type, String version) {
        if (version == null) {
            return;
        }
        consentService.checkVersion(type, version);
        if (!consentService.isCurrent(patient.getId(), type)) {
            choices.add(new Choice(type, version));
        }
    }

    private void grantAll(Patient patient, ConsentRequest request, List<Choice> choices, ConsentChannel channel,
            Long grantedBy) {
        for (Choice choice : choices) {
            consentService.grant(patient, choice.type(), choice.version(), channel, grantedBy, request.getId(), null);
        }
    }

    private void checkCanReceive(Patient patient) {
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PatientConsents.PATIENT_BLOCKED);
        }
        if (patient.getEmail() == null) {
            throw new BusinessRuleException(NO_EMAIL);
        }
        consentService.representativeLabelOf(patient);
    }

    private SentRequest issue(Patient patient, Instant now) {
        // uq_consent_requests_open: close the open request before the new one is inserted
        requestRepository.closeOpen(patient.getId(), now);
        String code = ConsentSecrets.newCode();
        String token = ConsentSecrets.newToken();
        ConsentRequest request = requestRepository.save(ConsentRequest.issue(patient.getId(), code, token, now,
                now.plus(properties.consents().codeTtl()), now.plus(properties.consents().linkTtl()),
                currentUserProvider.currentUserId().orElse(null)));
        auditLogService.record(AuditAction.CONSENT_CODE_SENT, AUDITED_ENTITY, request.getId());
        boolean forRepresentative = patient.needsRepresentative(ClinicCalendar.today(clock));
        String recipient = forRepresentative ? patient.getRepresentative().fullName() : patient.fullName();
        mail.send(new ConsentCodeMail.ConsentCodeEmail(patient.getEmail(), recipient, patient.getFirstName(),
                forRepresentative, code, token));
        log.info("Consent request sent patientId={} requestId={}", patient.getId(), request.getId());
        return sent(request);
    }

    private SentRequest sent(ConsentRequest request) {
        return new SentRequest(request.getCreatedAt(), request.getCodeExpiresAt(), request.getLinkExpiresAt(),
                Math.max(0, properties.consents().maxAttempts() - request.getFailedAttempts()), request.isCodeUsed());
    }

    private static String wrongCode(int left) {
        if (left <= 0) {
            return WRONG_CODE_NONE_LEFT;
        }
        return left == 1 ? WRONG_CODE_ONE_LEFT : WRONG_CODE.formatted(left);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private record Choice(ConsentType type, String version) {
    }

    /**
     * The open request of a patient: when it was sent, when its code and its link expire, the attempts left and
     * whether its code was already used at the desk (MEJ-22: the link keeps working for the portal).
     */
    public record SentRequest(Instant sentAt, Instant codeExpiresAt, Instant linkExpiresAt, int attemptsLeft,
            boolean codeUsed) {
    }

    /**
     * What the page of a link sends (MEJ-22): the token, the versions of the consents accepted (null to leave one as
     * it is) and the password of the portal account with its confirmation (both null to accept without it).
     */
    public record LinkAcceptance(String token, String dataProcessingVersion, String emailCommunicationsVersion,
            String password, String passwordConfirmation) {

        /** Never print the token or the password, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "LinkAcceptance[...]";
        }

    }

    /**
     * What the page of a link shows.
     *
     * @param firstName the first names of the patient or, under 15, of its legal representative
     * @param patientFirstName the first names of the patient, named when the representative accepts (D154)
     * @param forRepresentative the representative gives the consents for a patient under 15
     * @param portalAccess what the page can do with the portal access (D151)
     */
    public record LinkView(String firstName, String patientFirstName, boolean forRepresentative,
            boolean dataProcessingCurrent, boolean emailCommunicationsCurrent, List<LegalText> texts,
            Instant expiresAt, PortalAccess portalAccess) {

        /** Never print personal data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "LinkView[...]";
        }

    }

}
