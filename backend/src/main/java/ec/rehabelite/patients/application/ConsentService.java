package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountProvisioning;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.patients.CareRestriction;
import ec.rehabelite.patients.ConsentChannel;
import ec.rehabelite.patients.ConsentStatus;
import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.LegalText;
import ec.rehabelite.patients.PatientCareRestricted;
import ec.rehabelite.patients.PatientConsentView;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.domain.ConsentRequestRepository;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientConsent;
import ec.rehabelite.patients.domain.PatientConsentRepository;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consents of the patients (MEJ-06). Since MEJ-16 only the patient gives and revokes them: with the code or the link
 * emailed to it ({@link ConsentRequestService}) or in the portal. The reception records a signature on paper, and a
 * revocation, only for a patient without email, with its reason. A patient under 15 gives them through its legal
 * representative (LOPDP art. 21). Revoking DATA_PROCESSING deactivates the portal account, cancels the future
 * appointments (TEC-17) and blocks new care; what was recorded is kept. Every change locks the patient row, so two
 * changes of the same patient go one after another.
 */
@Service
@RequiredArgsConstructor
public class ConsentService implements PatientConsents {

    static final String AUDITED_ENTITY = "PatientConsent";
    static final String OUTDATED_TEXT = "El texto del consentimiento cambió. Revíselo de nuevo con el paciente antes "
            + "de registrarlo.";
    static final String ALREADY_CURRENT = "El paciente ya tiene vigente ese consentimiento.";
    static final String NOTHING_TO_REVOKE = "El paciente no tiene vigente ese consentimiento.";
    static final String NO_LINKED_PATIENT = "La cuenta no tiene un paciente vinculado.";
    static final String HAS_EMAIL = "El paciente tiene correo: acepta el consentimiento con el código que se le envía.";
    static final String REVOKES_IN_PORTAL = "El paciente tiene correo: revoca el consentimiento desde su portal.";
    static final String PAPER_ONLY_DATA_PROCESSING =
            "La firma física solo registra el consentimiento para el tratamiento de datos.";
    static final String REPRESENTATIVE_MISSING = "El paciente tiene menos de 15 años: la recepción debe registrar a "
            + "su representante legal antes del consentimiento.";

    private static final Logger log = LoggerFactory.getLogger(ConsentService.class);

    private final PatientRepository patientRepository;
    private final PatientConsentRepository consentRepository;
    private final ConsentRequestRepository requestRepository;
    private final LegalTextCatalog legalTexts;
    private final AccountProvisioning accounts;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** The status of each consent type of the patient, DATA_PROCESSING first. */
    @Transactional(readOnly = true)
    public List<PatientConsentView> consentsOf(Long patientId) {
        findPatient(patientId);
        return views(consentRepository.findByPatientIdOrderByGrantedAtDescIdDesc(patientId));
    }

    /** Every consent of the patient, the most recent first. */
    @Transactional(readOnly = true)
    public List<PatientConsent> historyOf(Long patientId) {
        findPatient(patientId);
        return consentRepository.findByPatientIdOrderByGrantedAtDescIdDesc(patientId);
    }

    /**
     * The DATA_PROCESSING consent of the patient as the record shows it (MEJ-16): pending since its registration day
     * when it was never given, revoked when the last one was revoked, current otherwise.
     */
    @Transactional(readOnly = true)
    public DataProcessingState dataProcessingStateOf(Patient patient) {
        if (consentRepository.existsOpen(patient.getId(), ConsentType.DATA_PROCESSING)) {
            return DataProcessingState.ofCurrent();
        }
        if (consentRepository.existsByPatientIdAndType(patient.getId(), ConsentType.DATA_PROCESSING)) {
            return DataProcessingState.ofRevoked();
        }
        return DataProcessingState.ofPendingSince(registrationDay(patient), ClinicCalendar.today(clock));
    }

    /** The day the patient was registered, in the clinic: a pending consent counts its days from it. */
    static LocalDate registrationDay(Patient patient) {
        return LocalDate.ofInstant(patient.getCreatedAt(), ClinicCalendar.ZONE);
    }

    /**
     * MEJ-16, the exception of a patient without email: the reception records the DATA_PROCESSING consent the patient
     * (or its legal representative, under 15) signed on paper, for the text in force, with the reason. Audited as
     * CREATE PatientConsent.
     *
     * @throws ResourceNotFoundException if the patient does not exist
     * @throws BusinessRuleException if the patient has an email, is blocked, needs a representative it does not have,
     *         or the version is not the one in force or is already current
     */
    @Transactional
    public List<PatientConsentView> signOnPaper(Long patientId, ConsentType type, String version, String reason) {
        Patient patient = lockPatient(patientId);
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PATIENT_BLOCKED);
        }
        if (patient.getEmail() != null) {
            throw new BusinessRuleException(HAS_EMAIL);
        }
        if (type != ConsentType.DATA_PROCESSING) {
            throw new BusinessRuleException(PAPER_ONLY_DATA_PROCESSING);
        }
        grant(patient, type, version, ConsentChannel.PHYSICAL_SIGNATURE,
                currentUserProvider.currentUserId().orElse(null), null, reason.strip());
        return consentsOf(patientId);
    }

    /**
     * MEJ-16, the exception of a patient without email (it has no portal): the reception records the revocation the
     * patient asked for, with the reason. Revoking DATA_PROCESSING deactivates the portal account, cancels the future
     * appointments (TEC-17) and blocks new care. Audited as STATUS_CHANGE PatientConsent.
     *
     * @throws ResourceNotFoundException if the patient does not exist
     * @throws BusinessRuleException if the patient has an email (it revokes in its portal) or the consent is not valid
     */
    @Transactional
    public List<PatientConsentView> revokeWithoutEmail(Long patientId, ConsentType type, String reason) {
        Patient patient = lockPatient(patientId);
        if (patient.getEmail() != null) {
            throw new BusinessRuleException(REVOKES_IN_PORTAL);
        }
        revoke(patient, type, ConsentChannel.PHYSICAL_SIGNATURE, reason.strip());
        return consentsOf(patientId);
    }

    /**
     * Revokes every open consent of a patient whose erasure request was accepted (channel ERASURE), without
     * deactivating the account: the erasure does that itself.
     */
    @Transactional
    public void revokeAllForErasure(Patient patient) {
        Long userId = currentUserProvider.currentUserId().orElse(null);
        Instant now = clock.instant();
        for (PatientConsent consent : consentRepository.findAllOpen(patient.getId())) {
            consent.revoke(userId, ConsentChannel.ERASURE, now);
            auditLogService.record(AuditAction.STATUS_CHANGE, AUDITED_ENTITY, consent.getId());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void checkCareAllowed(Long patientId) {
        Patient patient = findPatient(patientId);
        checkCareAllowed(patient);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockCareAllowed(Long patientId) {
        Patient patient = patientRepository.findForShare(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
        checkCareAllowed(patient);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockBookingAllowed(Long patientId) {
        Patient patient = patientRepository.findForShare(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PATIENT_BLOCKED);
        }
        if (!consentRepository.existsOpen(patientId, ConsentType.DATA_PROCESSING)
                && consentRepository.existsByPatientIdAndType(patientId, ConsentType.DATA_PROCESSING)) {
            throw new BusinessRuleException(CONSENT_REVOKED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> pendingAmong(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> pending = new HashSet<>(patientIds);
        pending.removeAll(consentRepository.patientsThatEverGave(patientIds, ConsentType.DATA_PROCESSING));
        return pending;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> careDenial(Long patientId) {
        return patientRepository.findById(patientId).flatMap(patient -> {
            if (patient.isBlocked()) {
                return Optional.of(PATIENT_BLOCKED);
            }
            return consentRepository.existsOpen(patientId, ConsentType.DATA_PROCESSING)
                    ? Optional.empty()
                    : Optional.of(NO_DATA_PROCESSING_CONSENT);
        });
    }

    /** The same check on a patient already read. */
    void checkCareAllowed(Patient patient) {
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PATIENT_BLOCKED);
        }
        if (!consentRepository.existsOpen(patient.getId(), ConsentType.DATA_PROCESSING)) {
            throw new BusinessRuleException(NO_DATA_PROCESSING_CONSENT);
        }
    }

    @Override
    public List<LegalText> consentTexts() {
        return legalTexts.consents();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientConsentView> ofPortalUser(Long userId) {
        return consentsOf(portalPatient(userId).getId());
    }

    @Override
    @Transactional
    public List<PatientConsentView> acceptFromPortal(Long userId, ConsentType type, String version) {
        Patient patient = lockPatient(portalPatient(userId).getId());
        grant(patient, type, version, ConsentChannel.PORTAL, userId, null, null);
        return consentsOf(patient.getId());
    }

    @Override
    @Transactional
    public List<PatientConsentView> revokeFromPortal(Long userId, ConsentType type) {
        Patient patient = lockPatient(portalPatient(userId).getId());
        revoke(patient, type, ConsentChannel.PORTAL, null);
        return consentsOf(patient.getId());
    }

    /**
     * Gives a consent of the patient, already locked, for the text in force; an earlier version is replaced. For a
     * patient under 15 the consent is its legal representative's (LOPDP art. 21), who must be registered. Audited as
     * CREATE PatientConsent. Not transactional itself: it runs in the caller's transaction.
     *
     * @param consentRequestId the request of the code or the link (MEJ-16), or null
     * @param exceptionReason why a patient without email signed on paper, or null
     * @throws BusinessRuleException if the patient is blocked, needs a representative it does not have, or the version
     *         is not the one in force or is already current
     */
    void grant(Patient patient, ConsentType type, String version, ConsentChannel channel, Long grantedBy,
            Long consentRequestId, String exceptionReason) {
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PATIENT_BLOCKED);
        }
        checkVersion(type, version);
        String representativeLabel = representativeLabelOf(patient);
        Instant now = clock.instant();
        consentRepository.findOpen(patient.getId(), type).ifPresent(open -> {
            if (open.getTextVersion().equals(version)) {
                throw new BusinessRuleException(ALREADY_CURRENT);
            }
            open.replace(now);
            // The partial unique index allows one open consent per type: close the earlier one first
            consentRepository.flush();
        });
        PatientConsent consent = consentRepository.save(PatientConsent.grant(patient.getId(), type, version, channel,
                grantedBy, now, new PatientConsent.Authentication(consentRequestId, exceptionReason,
                        representativeLabel)));
        auditLogService.record(AuditAction.CREATE, AUDITED_ENTITY, consent.getId());
        log.info("Consent given patientId={} type={} channel={} consentId={}", consent.getPatientId(),
                consent.getType(), consent.getChannel(), consent.getId());
    }

    /**
     * Who gives the consent of a patient under 15 (LOPDP art. 21): its legal representative, as kept with the
     * consent; null from 15 on, when the patient gives it.
     *
     * @throws BusinessRuleException if the patient is under 15 and has no representative
     */
    String representativeLabelOf(Patient patient) {
        if (!patient.needsRepresentative(ClinicCalendar.today(clock))) {
            return null;
        }
        LegalRepresentative representative = patient.getRepresentative();
        if (representative == null) {
            throw new BusinessRuleException(REPRESENTATIVE_MISSING);
        }
        return representative.label();
    }

    /** Whether the consent of the type is open for the version in force: nothing to accept for it. */
    boolean isCurrent(Long patientId, ConsentType type) {
        String current = legalTexts.currentVersion(type);
        return consentRepository.findOpen(patientId, type).filter(open -> open.getTextVersion().equals(current))
                .isPresent();
    }

    boolean hasOpen(Long patientId, ConsentType type) {
        return consentRepository.existsOpen(patientId, type);
    }

    private void revoke(Patient patient, ConsentType type, ConsentChannel channel, String reason) {
        PatientConsent open = consentRepository.findOpen(patient.getId(), type)
                .orElseThrow(() -> new BusinessRuleException(NOTHING_TO_REVOKE));
        Long userId = currentUserProvider.currentUserId().orElse(null);
        open.revoke(userId, channel, clock.instant(), reason);
        auditLogService.record(AuditAction.STATUS_CHANGE, AUDITED_ENTITY, open.getId());
        log.info("Consent revoked patientId={} type={} channel={} by={}", patient.getId(), type, channel, userId);
        if (type == ConsentType.DATA_PROCESSING) {
            // MEJ-22 (adjustment 3): a link still open after the code could create the portal account
            requestRepository.closeOpen(patient.getId(), clock.instant());
            if (patient.getPortalUserId() != null) {
                accounts.deactivate(patient.getPortalUserId());
            }
            events.publishEvent(new PatientCareRestricted(patient.getId(), CareRestriction.CONSENT_REVOKED));
        }
    }

    void checkVersion(ConsentType type, String version) {
        if (!legalTexts.currentVersion(type).equals(version)) {
            throw new BusinessRuleException(OUTDATED_TEXT);
        }
    }

    private List<PatientConsentView> views(List<PatientConsent> history) {
        return Arrays.stream(ConsentType.values()).map(type -> view(type, history.stream()
                .filter(consent -> consent.getType() == type).findFirst().orElse(null))).toList();
    }

    private PatientConsentView view(ConsentType type, PatientConsent latest) {
        String current = legalTexts.currentVersion(type);
        if (latest == null) {
            return new PatientConsentView(type, ConsentStatus.PENDING, null, current, null, null, null, null);
        }
        ConsentStatus status;
        if (latest.isRevoked()) {
            status = ConsentStatus.REVOKED;
        } else if (latest.getTextVersion().equals(current)) {
            status = ConsentStatus.CURRENT;
        } else {
            status = ConsentStatus.PREVIOUS_VERSION;
        }
        return new PatientConsentView(type, status, latest.getTextVersion(), current, latest.getChannel(),
                latest.getGrantedAt(), latest.getRevokedAt(), latest.getRevocationChannel());
    }

    private Patient findPatient(Long patientId) {
        return patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
    }

    Patient lockPatient(Long patientId) {
        return patientRepository.findForUpdate(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
    }

    private Patient portalPatient(Long userId) {
        return patientRepository.findByPortalUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(NO_LINKED_PATIENT));
    }

    /**
     * The DATA_PROCESSING consent of a patient as the record shows it (MEJ-16).
     *
     * @param pending never given ("Consentimiento pendiente"); it blocks care but not booking
     * @param revoked the last one was revoked
     * @param pendingSince the registration day while pending, otherwise null
     * @param pendingDays the days since then, while pending
     */
    public record DataProcessingState(boolean pending, boolean revoked, LocalDate pendingSince, Long pendingDays) {

        static DataProcessingState ofCurrent() {
            return new DataProcessingState(false, false, null, null);
        }

        static DataProcessingState ofRevoked() {
            return new DataProcessingState(false, true, null, null);
        }

        static DataProcessingState ofPendingSince(LocalDate since, LocalDate today) {
            return new DataProcessingState(true, false, since, Math.max(0, ChronoUnit.DAYS.between(since, today)));
        }

    }

}
