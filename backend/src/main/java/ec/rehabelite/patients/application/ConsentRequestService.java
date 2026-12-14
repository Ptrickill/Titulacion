package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.ConsentCodeMail;
import ec.rehabelite.auth.CurrentUserProvider;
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
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    private static final Logger log = LoggerFactory.getLogger(ConsentRequestService.class);

    private final ConsentRequestRepository requestRepository;
    private final PatientRepository patientRepository;
    private final ConsentService consentService;
    private final ConsentCodeAttempts codeAttempts;
    private final InvalidLinkAttempts invalidLinks;
    private final ConsentCodeMail mail;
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
     * the channel EMAIL_CODE and the request, and audited as CREATE PatientConsent; the request is spent. A wrong code
     * is counted even though the answer is an error, and after {@code app.consents.max-attempts} the code stops
     * working.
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
        ConsentRequest request = requestRepository.findOpen(patientId)
                .filter(open -> open.acceptsCode(now, maxAttempts))
                .orElseThrow(() -> new BusinessRuleException(CODE_NOT_VALID));
        String typed = code == null ? "" : code.strip();
        if (!ConsentSecrets.looksLikeCode(typed) || !request.matchesCode(typed)) {
            int left = maxAttempts - codeAttempts.recordFailure(request.getId());
            log.info("Wrong consent code patientId={} requestId={} attemptsLeft={}", patientId, request.getId(),
                    Math.max(0, left));
            throw new BusinessRuleException(wrongCode(left));
        }
        give(patient, request, choices, ConsentChannel.EMAIL_CODE, currentUserProvider.currentUserId().orElse(null),
                now);
    }

    /**
     * The public page of the link shows what it asks for: the first names of the patient, or of its legal
     * representative for a patient under 15, which consents are already in force and the texts. Never the email.
     *
     * @throws InvalidRequestException with the same message for any link that does not work, or an address that tried
     *         too many of them
     */
    @Transactional(readOnly = true)
    public LinkView lookup(String token, String clientAddress) {
        ConsentRequest request = usableRequest(token, clientAddress, false);
        Patient patient = patientRepository.findById(request.getPatientId()).orElseThrow();
        if (patient.isBlocked()) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        boolean forRepresentative = patient.needsRepresentative(ClinicCalendar.today(clock));
        LegalRepresentative representative = patient.getRepresentative();
        String firstName = forRepresentative && representative != null
                ? representative.firstName()
                : patient.getFirstName();
        return new LinkView(firstName, forRepresentative,
                consentService.isCurrent(patient.getId(), ConsentType.DATA_PROCESSING),
                consentService.isCurrent(patient.getId(), ConsentType.EMAIL_COMMUNICATIONS),
                consentService.consentTexts(), request.getLinkExpiresAt());
    }

    /**
     * From the link of its email, the patient (or its representative) accepts its consents: each one with the channel
     * EMAIL_LINK and the request, without a user, audited as CREATE PatientConsent with the client address; the request
     * is spent.
     *
     * @throws InvalidRequestException with the same message for any link that does not work, or an address that tried
     *         too many of them; or if no consent is chosen
     * @throws BusinessRuleException if a version is not the one in force
     */
    @Transactional
    public void acceptWithLink(String token, String dataProcessingVersion, String emailCommunicationsVersion,
            String clientAddress) {
        ConsentRequest request = usableRequest(token, clientAddress, true);
        Patient patient = consentService.lockPatient(request.getPatientId());
        if (patient.isBlocked()) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        List<Choice> choices;
        try {
            choices = choices(patient, dataProcessingVersion, emailCommunicationsVersion);
        } catch (BusinessRuleException ex) {
            throw ConsentService.OUTDATED_TEXT.equals(ex.getMessage())
                    ? new BusinessRuleException(LINK_OUTDATED_TEXT)
                    : ex;
        }
        give(patient, request, choices, ConsentChannel.EMAIL_LINK, null, clock.instant());
    }

    private ConsentRequest usableRequest(String token, String clientAddress, boolean lock) {
        if (invalidLinks.isBlocked(clientAddress)) {
            throw new InvalidRequestException(INVALID_LINK);
        }
        Instant now = clock.instant();
        Optional<ConsentRequest> request = token == null || token.isBlank()
                ? Optional.empty()
                : lock
                        ? requestRepository.findForUseByLink(ConsentSecrets.tokenHash(token.strip()))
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

    private void give(Patient patient, ConsentRequest request, List<Choice> choices, ConsentChannel channel,
            Long grantedBy, Instant now) {
        for (Choice choice : choices) {
            consentService.grant(patient, choice.type(), choice.version(), channel, grantedBy, request.getId(), null);
        }
        request.markUsed(now);
        log.info("Consent request used patientId={} requestId={} channel={} consents={}", patient.getId(),
                request.getId(), channel, choices.size());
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
                Math.max(0, properties.consents().maxAttempts() - request.getFailedAttempts()));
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

    /** The open request of a patient: when it was sent, when its code and its link expire, and the attempts left. */
    public record SentRequest(Instant sentAt, Instant codeExpiresAt, Instant linkExpiresAt, int attemptsLeft) {
    }

    /**
     * What the page of a link shows.
     *
     * @param firstName the first names of the patient or, under 15, of its legal representative
     * @param forRepresentative the representative gives the consents for a patient under 15
     */
    public record LinkView(String firstName, boolean forRepresentative, boolean dataProcessingCurrent,
            boolean emailCommunicationsCurrent, List<LegalText> texts, Instant expiresAt) {

        /** Never print personal data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "LinkView[...]";
        }

    }

}
