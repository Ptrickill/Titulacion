package ec.rehabelite.patients.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.patients.domain.ReimbursementForm;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The official blank reimbursement form of the patient's private insurer (MEJ-21), for the physiotherapist to print and
 * fill in by hand. The form carries no data of the patient, but which form it is reveals the insurer: each one is
 * audited as EXPORT Patient.
 */
@Service
@RequiredArgsConstructor
public class ReimbursementFormService {

    static final String NO_FORM = "No hay una hoja de reembolso disponible para la aseguradora de este paciente.";

    private static final Logger log = LoggerFactory.getLogger(ReimbursementFormService.class);

    private final PatientRepository patientRepository;
    private final ReimbursementFormCatalog catalog;
    private final AuditLogService auditLogService;

    /** The form of a patient: the name the user sees and the PDF exactly as stored. */
    public record PrintableForm(String fileName, byte[] content) {

        @Override
        public boolean equals(Object other) {
            return other instanceof PrintableForm form && fileName.equals(form.fileName)
                    && Arrays.equals(content, form.content);
        }

        @Override
        public int hashCode() {
            return 31 * fileName.hashCode() + Arrays.hashCode(content);
        }

        /** Never print the content, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "PrintableForm[" + fileName + "]";
        }

    }

    /**
     * The form of the patient's insurer, audited as EXPORT Patient.
     *
     * @throws ResourceNotFoundException if the patient does not exist, or its insurer has no form (no insurance, no
     *                                   insurer recorded yet, Saludsa, "Otra", or blocked by an erasure)
     */
    @Transactional
    public PrintableForm formOf(Long patientId) {
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(PatientRegistrationService.PATIENT_NOT_FOUND));
        ReimbursementForm form = ReimbursementForm.of(patient.insurer())
                .orElseThrow(() -> new ResourceNotFoundException(NO_FORM));
        byte[] content = catalog.content(form);
        auditLogService.record(AuditAction.EXPORT, PatientRegistrationService.AUDITED_ENTITY, patient.getId());
        log.info("Reimbursement form exported patientId={}", patient.getId());
        return new PrintableForm(form.fileName(), content);
    }

}
