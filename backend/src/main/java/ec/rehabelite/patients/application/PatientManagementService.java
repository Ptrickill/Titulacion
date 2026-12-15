package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountProvisioning;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.OwnPatientData;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientIdentification;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.patients.domain.PersonalData;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Patient search and update of personal data (HU-06). The national ID and the medical record number never change,
 * and clinical data is never handled here. Since MEJ-02 the portal account follows the patient: its name is always
 * the patient's names, and editing the email changes the account's email too.
 */
@Service
@RequiredArgsConstructor
public class PatientManagementService {

    private static final Logger log = LoggerFactory.getLogger(PatientManagementService.class);

    static final int ADMISSION_WINDOW_DAYS = 5;
    static final String PORTAL_NEEDS_EMAIL = "El paciente tiene acceso al portal: su correo no se puede quitar.";
    static final String NO_LINKED_PATIENT = "La cuenta no tiene un paciente vinculado.";
    static final String ADMISSION_OUTSIDE_REGISTRATION =
            "La fecha de ingreso puede ser de hasta 5 días antes del registro del paciente.";

    private final PatientRepository patientRepository;
    private final PatientIdentityRules identityRules;
    private final AccountProvisioning accounts;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ConsentRequestService consentRequests;
    private final Clock clock;

    /** Partial, accent- and case-insensitive search by name, or by the beginning of the national ID. */
    @Transactional(readOnly = true)
    public Page<Patient> search(String query, Pageable pageable) {
        return patientRepository.search(query, pageable);
    }

    /**
     * Replaces the admission date and the personal data, recording who and when (updated_by, updated_at) and
     * auditing UPDATE. Sending the data the patient already has changes nothing and is not audited. With a portal
     * account (MEJ-02), the account takes the patient's names, and a new email starts the account's change of email
     * (audited as EMAIL_CHANGE User; see {@link AccountProvisioning#changeEmail}).
     *
     * @throws ResourceNotFoundException if the patient does not exist
     * @throws ec.rehabelite.shared.domain.ConflictException if the new email belongs to a staff member or to another
     *         account (see {@link PatientIdentityRules})
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the birth date is after the admission date, the
     *         email changes while the portal account is deactivated, or the patient is blocked by an erasure request
     *         (MEJ-06)
     * @throws InvalidRequestException if the admission date changes to more than 5 days before the patient's
     *         registration day or after it (MEJ-14)
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the link to the new email cannot be sent;
     *         nothing changes then
     */
    @Transactional
    public Patient update(Long patientId, LocalDate admissionDate, PersonalData data) {
        return update(patientId, null, admissionDate, data);
    }

    /**
     * Same as {@link #update(Long, LocalDate, PersonalData)}, and MEJ-15: the identification, or null to keep it. The
     * one registered is always accepted; a patient with a passport may renew it or register its national ID once,
     * keeping the medical record number; a national ID never changes.
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the national ID changes or a patient with a national
     *         ID sends a passport
     * @throws ec.rehabelite.shared.domain.ConflictException if the new national ID or passport is already registered
     */
    @Transactional
    public Patient update(Long patientId, PatientIdentification identification, LocalDate admissionDate,
            PersonalData data) {
        return update(patientId, identification, admissionDate, data, null, false);
    }

    /**
     * Same as {@link #update(Long, PatientIdentification, LocalDate, PersonalData)}, and MEJ-16: the legal
     * representative replaces the registered one (null removes it), required for a patient under 15. A patient with a
     * portal account keeps an email. A new email closes the open consent request: its code went to the previous one.
     *
     * @throws InvalidRequestException if a patient under 15 has no representative
     * @throws BusinessRuleException if the email of a patient with a portal account is removed
     */
    @Transactional
    public Patient update(Long patientId, PatientIdentification identification, LocalDate admissionDate,
            PersonalData data, LegalRepresentative representative) {
        return update(patientId, identification, admissionDate, data, representative, true);
    }

    private Patient update(Long patientId, PatientIdentification identification, LocalDate admissionDate,
            PersonalData data, LegalRepresentative representative, boolean replaceRepresentative) {
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PatientConsents.PATIENT_BLOCKED);
        }
        boolean identificationChanged = identification != null && !identification.equals(patient.identification());
        if (identificationChanged) {
            String problem = patient.identificationProblem(identification);
            if (problem != null) {
                throw new BusinessRuleException(problem);
            }
        }
        checkAdmissionDate(patient, admissionDate);
        if (identificationChanged) {
            identityRules.checkIdentification(identification, patient.getId());
        }
        boolean emailChanged = !Objects.equals(data.email(), patient.getEmail());
        if (emailChanged) {
            if (data.email() == null && patient.getPortalUserId() != null) {
                throw new BusinessRuleException(PORTAL_NEEDS_EMAIL);
            }
            identityRules.checkEmail(data.email(), patient.getPortalUserId());
        }
        LegalRepresentative newRepresentative = replaceRepresentative ? representative : patient.getRepresentative();
        if (newRepresentative == null && data.birthDate() != null
                && Period.between(data.birthDate(), ClinicCalendar.today(clock)).getYears()
                        < LegalRepresentative.CONSENT_AGE) {
            throw new InvalidRequestException(LegalRepresentative.REQUIRED_MESSAGE);
        }

        Long updatedBy = currentUserProvider.currentUserId().orElse(null);
        Instant now = clock.instant();
        boolean changed = patient.update(identification, admissionDate, data, updatedBy, now);
        changed |= patient.replaceRepresentative(newRepresentative, updatedBy, now);
        if (changed) {
            auditLogService.record(AuditAction.UPDATE, PatientRegistrationService.AUDITED_ENTITY, patient.getId());
            log.info("Patient updated patientId={} updatedBy={}", patient.getId(), updatedBy);
        }
        if (emailChanged) {
            // MEJ-16: the code and the link of the open request went to the previous email
            consentRequests.closeOpen(patient.getId());
        }
        if (patient.getPortalUserId() != null) {
            accounts.rename(patient.getPortalUserId(), patient.fullName());
            if (emailChanged) {
                accounts.changeEmail(patient.getPortalUserId(), patient.getEmail());
            }
        }
        return patient;
    }

    /**
     * MEJ-20: the patient linked to the portal account, to review its own data.
     *
     * @throws ResourceNotFoundException if the account has no patient
     */
    @Transactional(readOnly = true)
    public Patient findOwn(Long portalUserId) {
        return patientRepository.findByPortalUserId(portalUserId)
                .orElseThrow(() -> new ResourceNotFoundException(NO_LINKED_PATIENT));
    }

    /**
     * MEJ-20: the patient of the portal account reviews and completes its own data ({@link OwnPatientData}); nothing
     * else of the patient nor of the account changes. The review is recorded even when nothing changes. A change is
     * audited as UPDATE Patient, attributed to the patient. A new email needs the current password (a wrong one counts
     * as a failed login attempt), follows the change of email of MEJ-02 (link to the new address, notice to the
     * previous one, EMAIL_CHANGE User) and closes the open consent request (MEJ-16).
     *
     * @throws ResourceNotFoundException if the account has no patient
     * @throws BusinessRuleException if the patient is blocked (MEJ-06), the email is removed (the portal needs it) or
     *         the current password is missing or wrong
     * @throws ec.rehabelite.shared.domain.ConflictException if the new email belongs to a staff member or another
     *         account
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the link to the new email cannot be sent
     */
    @Transactional
    public Patient updateOwnData(Long portalUserId, OwnPatientData data, String currentPassword) {
        Patient patient = findOwn(portalUserId);
        if (patient.isBlocked()) {
            throw new BusinessRuleException(PatientConsents.PATIENT_BLOCKED);
        }
        boolean emailChanged = !Objects.equals(data.email(), patient.getEmail());
        if (emailChanged) {
            if (data.email() == null) {
                throw new BusinessRuleException(PORTAL_NEEDS_EMAIL);
            }
            // First, so a wrong password is counted even though this request then fails
            accounts.verifyPassword(portalUserId, currentPassword);
            identityRules.checkEmail(data.email(), portalUserId);
        }
        Instant now = clock.instant();
        if (patient.updateOwnData(data, portalUserId, now)) {
            auditLogService.record(AuditAction.UPDATE, PatientRegistrationService.AUDITED_ENTITY, patient.getId());
            log.info("Patient updated its own data patientId={}", patient.getId());
        }
        patient.markPersonalDataReviewed(now);
        if (emailChanged) {
            consentRequests.closeOpen(patient.getId());
            accounts.changeEmail(portalUserId, patient.getEmail());
        }
        return patient;
    }

    /**
     * MEJ-14: an unchanged admission date is kept, however old (patients registered before the rule); a corrected one
     * must stay between 5 days before the registration day of the patient (in the clinic) and that day.
     */
    private static void checkAdmissionDate(Patient patient, LocalDate admissionDate) {
        if (admissionDate.equals(patient.getAdmissionDate())) {
            return;
        }
        LocalDate registered = LocalDate.ofInstant(patient.getCreatedAt(), ClinicCalendar.ZONE);
        if (admissionDate.isAfter(registered) || admissionDate.isBefore(registered.minusDays(ADMISSION_WINDOW_DAYS))) {
            throw new InvalidRequestException(ADMISSION_OUTSIDE_REGISTRATION);
        }
    }

}
