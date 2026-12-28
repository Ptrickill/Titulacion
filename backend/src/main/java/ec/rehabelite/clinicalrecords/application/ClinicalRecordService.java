package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.clinicalrecords.TreatmentOpened;
import ec.rehabelite.clinicalrecords.domain.ClinicalHistoryData;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecord;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentData;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Initial assessment (HU-07): creates the patient's clinical record with its first treatment, and opens new
 * treatments on an existing record. The authenticated physiotherapist becomes the current responsible of each
 * treatment. HU-09 edits the habits and medical history. Patients are looked up only through
 * {@link PatientDirectory}.
 */
@Service
@RequiredArgsConstructor
public class ClinicalRecordService {

    static final String CLINICAL_RECORD_ENTITY = "ClinicalRecord";
    static final String TREATMENT_ENTITY = "Treatment";
    static final String PATIENT_NOT_FOUND = "El paciente no existe.";
    static final String CLINICAL_RECORD_NOT_FOUND = "El historial clínico no existe.";
    static final String PATIENT_WITHOUT_CLINICAL_RECORD = "El paciente no tiene historial clínico.";
    static final String CLINICAL_RECORD_EXISTS = "El paciente ya tiene un historial clínico.";
    static final String DIAGNOSIS_NOT_FOUND = "El diagnóstico CIE-10 no existe en el catálogo.";
    static final String DIAGNOSIS_NOT_SELECTABLE =
            "Ese código CIE-10 no se puede usar como diagnóstico principal. Elija otro del catálogo.";
    /** Problem property with the id of the record the patient already has. */
    static final String EXISTING_CLINICAL_RECORD_ID = "existingClinicalRecordId";

    private static final Logger log = LoggerFactory.getLogger(ClinicalRecordService.class);

    private final ClinicalRecordRepository clinicalRecordRepository;
    private final TreatmentRepository treatmentRepository;
    private final PatientDirectory patientDirectory;
    private final PatientConsents patientConsents;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Creates the clinical record and its first treatment, IN_ASSESSMENT (MEJ-13), and audits both as CREATE.
     * Publishes {@link TreatmentOpened} in the same transaction.
     *
     * @throws ResourceNotFoundException if the patient does not exist
     * @throws ConflictException if the patient already has a clinical record (its id in existingClinicalRecordId)
     * @throws BusinessRuleException if the chief complaint is blank, or the patient has no valid DATA_PROCESSING
     *         consent or is blocked (MEJ-06)
     */
    @Transactional
    public ClinicalRecord create(Long patientId, ClinicalHistoryData history, TreatmentData treatment) {
        if (patientDirectory.find(patientId).isEmpty()) {
            throw new ResourceNotFoundException(PATIENT_NOT_FOUND);
        }
        clinicalRecordRepository.findByPatientId(patientId).ifPresent(existing -> {
            throw new ConflictException(CLINICAL_RECORD_EXISTS, Map.of(EXISTING_CLINICAL_RECORD_ID, existing.getId()));
        });
        // MEJ-06: a valid consent to process the data, and a patient not blocked by an erasure request
        patientConsents.checkCareAllowed(patientId);
        Long physiotherapistId = currentPhysiotherapistId();
        Instant now = clock.instant();

        ClinicalRecord record = ClinicalRecord.create(patientId, history, physiotherapistId, now);
        Treatment first = record.openTreatment(treatment, physiotherapistId, ClinicCalendar.today(clock), now);
        clinicalRecordRepository.save(record);
        events.publishEvent(new TreatmentOpened(patientId, first.getId(), physiotherapistId));

        auditLogService.record(AuditAction.CREATE, CLINICAL_RECORD_ENTITY, record.getId());
        auditLogService.record(AuditAction.CREATE, TREATMENT_ENTITY, first.getId());
        log.info("Clinical record created clinicalRecordId={} patientId={} treatmentId={} createdBy={}",
                record.getId(), patientId, first.getId(), physiotherapistId);
        return record;
    }

    /**
     * Opens a new treatment IN_ASSESSMENT (MEJ-13) on an existing record and audits it as CREATE. Publishes
     * {@link TreatmentOpened} in the same transaction.
     *
     * @throws ResourceNotFoundException if the clinical record does not exist
     * @throws BusinessRuleException if a treatment is still open (active or in assessment), the chief complaint is
     *         blank, or the patient has no valid DATA_PROCESSING consent or is blocked (MEJ-06)
     */
    @Transactional
    public Treatment openTreatment(Long clinicalRecordId, TreatmentData treatment) {
        ClinicalRecord record = clinicalRecordRepository.findById(clinicalRecordId)
                .orElseThrow(() -> new ResourceNotFoundException(CLINICAL_RECORD_NOT_FOUND));
        patientConsents.checkCareAllowed(record.getPatientId());
        Long physiotherapistId = currentPhysiotherapistId();

        Treatment opened = record.openTreatment(treatment, physiotherapistId, ClinicCalendar.today(clock),
                clock.instant());
        // The record is already managed: persist the new treatment itself (saving the record would merge it, and
        // merge does not cascade to a new treatment)
        treatmentRepository.save(opened);
        events.publishEvent(new TreatmentOpened(record.getPatientId(), opened.getId(), physiotherapistId));

        auditLogService.record(AuditAction.CREATE, TREATMENT_ENTITY, opened.getId());
        log.info("Treatment opened treatmentId={} clinicalRecordId={} createdBy={}", opened.getId(),
                record.getId(), physiotherapistId);
        return opened;
    }

    /**
     * Replaces the habits and medical history of the patient's record (HU-09); the treatments are not touched. A real
     * change sets updatedBy/updatedAt and is audited as UPDATE; the same data changes and audits nothing.
     *
     * @throws ResourceNotFoundException if the patient does not exist or has no clinical record
     */
    @Transactional
    public ClinicalRecord updateHistory(Long patientId, ClinicalHistoryData history) {
        ClinicalRecord record = clinicalRecordRepository.findByPatientId(patientId)
                .orElseThrow(() -> recordNotFound(patientId));
        Long physiotherapistId = currentPhysiotherapistId();

        if (record.update(history, physiotherapistId, clock.instant())) {
            auditLogService.record(AuditAction.UPDATE, CLINICAL_RECORD_ENTITY, record.getId());
            log.info("Clinical record updated clinicalRecordId={} updatedBy={}", record.getId(), physiotherapistId);
        }
        return record;
    }

    /** 404 that tells an unknown patient apart from a patient without a record. */
    private ResourceNotFoundException recordNotFound(Long patientId) {
        return new ResourceNotFoundException(patientDirectory.find(patientId).isEmpty()
                ? PATIENT_NOT_FOUND
                : PATIENT_WITHOUT_CLINICAL_RECORD);
    }

    private Long currentPhysiotherapistId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("A clinical record needs an authenticated user"));
    }

}
