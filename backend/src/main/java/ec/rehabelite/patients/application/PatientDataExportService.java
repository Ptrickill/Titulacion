package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.AccountProvisioning;
import ec.rehabelite.auth.CurrentUser;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.patients.ConsentChannel;
import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.domain.DataRequestStatus;
import ec.rehabelite.patients.domain.DataRequestType;
import ec.rehabelite.patients.domain.DataSubjectRequestRepository;
import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.PatientConsentRepository;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.patients.domain.RepresentativeRelationship;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Export of the personal data of a patient (MEJ-06) that the reception hands to the data subject (rights of access and
 * portability): personal and contact data, the portal account, the consents and the requests. Never clinical data:
 * the physiotherapist exports the clinical record from the record view. Audited as EXPORT Patient.
 */
@Service
@RequiredArgsConstructor
public class PatientDataExportService {

    private static final Logger log = LoggerFactory.getLogger(PatientDataExportService.class);

    private final PatientRepository patientRepository;
    private final PatientConsentRepository consentRepository;
    private final DataSubjectRequestRepository requestRepository;
    private final AccountProvisioning accounts;
    private final AddressFormatter addressFormatter;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /** The export: who generated it and when, and the patient's personal data, account, consents and requests. */
    public record PatientDataExport(Instant generatedAt, String generatedBy, PersonalDataExport patient,
            PortalAccountExport portalAccount, List<ConsentExport> consents, List<RequestExport> requests) {

        /** Never print personal data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "PatientDataExport[...]";
        }

    }

    /**
     * Admission, personal and contact data; email, phone, address, occupation, education level, insurance, ethnic
     * self-identification and religion are null after an accepted erasure. MEJ-15: the type of identification, the
     * national ID or the passport (the other one null) and the identification as shown. MEJ-17: the private insurer
     * as shown, or null.
     */
    public record PersonalDataExport(Long id, IdentificationType identificationType, String nationalId,
            String passportCountry, String passportNumber, String identification, String medicalRecordNumber,
            String firstName, String lastName, LocalDate birthDate, String sex, String phone, String email, String address,
            String occupation, String educationLevel, Boolean hasHealthInsurance, String healthInsurer,
            String ethnicSelfIdentification,
            String religion, LocalDate admissionDate, Instant registeredAt, Instant blockedAt,
            RepresentativeExport legalRepresentative) {
    }

    /** MEJ-16: the legal representative of a patient under 15, kept after an erasure; null when there is none. */
    public record RepresentativeExport(String firstName, String lastName, String identification,
            RepresentativeRelationship relationship) {
    }

    /** The portal account: its status and last access, never its credentials. Null when the patient has none. */
    public record PortalAccountExport(String status, Instant lastLoginAt) {
    }

    /**
     * A consent of the history. MEJ-16: why a patient without email signed on paper or had its revocation recorded at
     * the desk, and who its legal representative was when it gave it, or null.
     */
    public record ConsentExport(ConsentType type, String textVersion, ConsentChannel channel, Instant grantedAt,
            Instant replacedAt, Instant revokedAt, ConsentChannel revocationChannel, String exceptionReason,
            String revocationReason, String representativeLabel) {
    }

    public record RequestExport(DataRequestType type, LocalDate receivedOn, DataRequestStatus status, String response,
            Instant resolvedAt) {
    }

    /**
     * The export of the patient's personal data, audited as EXPORT Patient.
     *
     * @throws ResourceNotFoundException if the patient does not exist
     */
    @Transactional
    public PatientDataExport export(Long patientId) {
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
        String address = addressFormatter.format(patient.getAddress());
        PersonalDataExport personal = new PersonalDataExport(patient.getId(), patient.getIdentificationType(),
                patient.getNationalId(), patient.getPassportCountry(), patient.getPassportNumber(),
                patient.identification().label(), patient.getMedicalRecordNumber(), patient.getFirstName(),
                patient.getLastName(), patient.getBirthDate(),
                patient.getSex().name(), patient.getPhone(), patient.getEmail(), address.isEmpty() ? null : address,
                patient.occupationText(), patient.getEducationLevel(), patient.getHasHealthInsurance(),
                patient.healthInsurerText(), patient.getEthnicSelfIdentification(), patient.getReligion(),
                patient.getAdmissionDate(), patient.getCreatedAt(), patient.getBlockedAt(),
                representative(patient.getRepresentative()));
        PortalAccountExport account = accounts.summary(patient.getPortalUserId())
                .map(summary -> new PortalAccountExport(summary.status().name(), summary.lastLoginAt()))
                .orElse(null);
        List<ConsentExport> consents = consentRepository.findByPatientIdOrderByGrantedAtDescIdDesc(patientId).stream()
                .map(c -> new ConsentExport(c.getType(), c.getTextVersion(), c.getChannel(), c.getGrantedAt(),
                        c.getReplacedAt(), c.getRevokedAt(), c.getRevocationChannel(), c.getExceptionReason(),
                        c.getRevocationReason(), c.getRepresentativeLabel()))
                .toList();
        List<RequestExport> requests = requestRepository.findByPatientIdOrderByReceivedOnDescIdDesc(patientId).stream()
                .map(r -> new RequestExport(r.getType(), r.getReceivedOn(), r.getStatus(), r.getResponse(),
                        r.getResolvedAt()))
                .toList();

        auditLogService.record(AuditAction.EXPORT, PatientRegistrationService.AUDITED_ENTITY, patient.getId());
        log.info("Patient personal data exported patientId={}", patient.getId());
        return new PatientDataExport(clock.instant(),
                currentUserProvider.currentUser().map(CurrentUser::fullName).orElse(null), personal, account, consents,
                requests);
    }

    private static RepresentativeExport representative(LegalRepresentative representative) {
        return representative == null ? null : new RepresentativeExport(representative.firstName(),
                representative.lastName(), representative.identification().label(), representative.relationship());
    }

    /**
     * The same export as a PDF, built inside the transaction: if it fails, no audit entry is left.
     *
     * @throws ResourceNotFoundException if the patient does not exist
     */
    @Transactional
    public byte[] exportPdf(Long patientId) {
        return PatientDataPdf.render(export(patientId));
    }

}
