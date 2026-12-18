package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.AssignedPatients;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.CurrentTreatmentView;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import ec.rehabelite.patients.PatientCard;
import ec.rehabelite.patients.PatientDirectory;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The physiotherapist's patient list (HU-07): the patients module pages and searches the patients, and this module
 * adds the clinical summary of each one with a single query per page. The summary is clinical data, so each record
 * shown is audited as READ (HU-18).
 * <p>
 * MEJ-13 (D92): "Asignados a mí" lists only the patients of the authenticated physiotherapist: those whose open
 * treatment (active or in assessment) it is the current responsible of, and those assigned to it by an initial
 * assessment appointment ({@link AssignedPatients}). A patient with an assigned specialist and no open treatment is
 * "Pendiente de valoración".
 */
@Service
@RequiredArgsConstructor
public class PhysioPatientService {

    private final PatientDirectory patientDirectory;
    private final ClinicalRecordRepository clinicalRecordRepository;
    private final TreatmentRepository treatmentRepository;
    private final AssignedPatients assignedPatients;
    private final StaffDirectory staffDirectory;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;

    /**
     * A patient with its clinical summary; {@code clinical} is null when the patient has no clinical record.
     *
     * @param assignedSpecialistId   MEJ-13: the user id of its assigned specialist, or null
     * @param assignedSpecialistName MEJ-13: the name of its assigned specialist, or null
     */
    public record PhysioPatient(PatientCard patient, CurrentTreatmentView clinical, Long assignedSpecialistId,
            String assignedSpecialistName) {

        /** MEJ-13: assigned by an initial assessment and without an open treatment yet. */
        public boolean pendingAssessment() {
            return assignedSpecialistId != null && (clinical == null || clinical.getTreatmentId() == null
                    || !TreatmentStatus.OPEN.contains(TreatmentStatus.valueOf(clinical.getStatus())));
        }
    }

    /** Not read-only: the audit entries are inserted in the same transaction. */
    @Transactional
    public Page<PhysioPatient> search(String query, boolean assignedToMe, Pageable pageable) {
        Page<PatientCard> patients;
        if (assignedToMe) {
            Long userId = currentUserProvider.currentUserId()
                    .orElseThrow(() -> new IllegalStateException("The patient list needs an authenticated user"));
            Set<Long> mine = new HashSet<>(treatmentRepository.findPatientIdsWithOpenTreatmentOf(userId));
            mine.addAll(assignedPatients.assignedTo(userId));
            patients = patientDirectory.searchAmong(query, mine, pageable);
        } else {
            patients = patientDirectory.search(query, pageable);
        }
        List<Long> ids = patients.getContent().stream().map(PatientCard::id).toList();
        Map<Long, CurrentTreatmentView> summaries = ids.isEmpty()
                ? Map.of()
                : clinicalRecordRepository.findCurrentTreatments(ids).stream()
                        .collect(Collectors.toMap(CurrentTreatmentView::getPatientId, Function.identity()));
        Map<Long, Long> assigned = ids.isEmpty() ? Map.of() : assignedPatients.assignedSpecialists(ids);
        Map<Long, String> names = assigned.isEmpty() ? Map.of()
                : staffDirectory.fullNames(new HashSet<>(assigned.values()));
        auditLogService.recordAll(AuditAction.READ, ClinicalRecordService.CLINICAL_RECORD_ENTITY,
                summaries.values().stream().map(CurrentTreatmentView::getClinicalRecordId).toList());
        return patients.map(patient -> {
            Long specialistId = assigned.get(patient.id());
            return new PhysioPatient(patient, summaries.get(patient.id()), specialistId,
                    specialistId == null ? null : names.get(specialistId));
        });
    }

}
