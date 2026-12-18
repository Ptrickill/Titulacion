package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.ClinicalRecordDocument;
import ec.rehabelite.clinicalrecords.ClinicalRecordDocument.ResponsiblePeriod;
import ec.rehabelite.clinicalrecords.ClinicalRecordDocument.StatusChangeDocument;
import ec.rehabelite.clinicalrecords.ClinicalRecordDocument.TreatmentDocument;
import ec.rehabelite.clinicalrecords.ClinicalRecordExportPort;
import ec.rehabelite.clinicalrecords.DocumentSection;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackground;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackgroundRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsent;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesis;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesisRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoalRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlan;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlanRepository;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecord;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignment;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignmentRepository;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatusChange;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatusChangeRepository;
import ec.rehabelite.clinicalrecords.domain.exam.Exam;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileInfo;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileRepository;
import ec.rehabelite.clinicalrecords.domain.exam.ExamRepository;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ClinicalRecordExportPort} (MEJ-06): the record with its treatments and diagnoses, every assignment and every
 * status change and, since MEJ-08, the structured assessment: one read per part for all the treatments, plus the lazy
 * collections of each part.
 */
@Service
@RequiredArgsConstructor
class ClinicalRecordExportService implements ClinicalRecordExportPort {

    private final ClinicalRecordRepository recordRepository;
    private final ResponsibleAssignmentRepository assignmentRepository;
    private final TreatmentStatusChangeRepository statusChangeRepository;
    private final ClinicalBackgroundRepository backgroundRepository;
    private final TreatmentAnamnesisRepository anamnesisRepository;
    private final AssessmentRepository assessmentRepository;
    private final TreatmentPlanRepository planRepository;
    private final TreatmentGoalRepository goalRepository;
    private final ProcedureConsentRepository procedureConsentRepository;
    private final ExamRepository examRepository;
    private final ExamFileRepository examFileRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<ClinicalRecordDocument> documentOf(Long patientId) {
        return recordRepository.findWithTreatmentsByPatientId(patientId).map(this::document);
    }

    private ClinicalRecordDocument document(ClinicalRecord record) {
        List<Treatment> treatments = record.getTreatments().stream()
                .sorted(Comparator.comparing(Treatment::getStartDate).thenComparing(Treatment::getId))
                .toList();
        List<Long> ids = treatments.stream().map(Treatment::getId).toList();
        Map<Long, List<ResponsibleAssignment>> assignments = ids.isEmpty() ? Map.of()
                : assignmentRepository.findAllByTreatmentIds(ids).stream()
                        .collect(Collectors.groupingBy(a -> a.getTreatment().getId()));
        Map<Long, List<TreatmentStatusChange>> changes = ids.isEmpty() ? Map.of()
                : statusChangeRepository.findAllByTreatmentIds(ids).stream()
                        .collect(Collectors.groupingBy(c -> c.getTreatment().getId()));
        Map<Long, TreatmentAnamnesis> anamneses = ids.isEmpty() ? Map.of()
                : anamnesisRepository.findByTreatmentIdIn(ids).stream()
                        .collect(Collectors.toMap(TreatmentAnamnesis::getTreatmentId, a -> a));
        Map<Long, Assessment> initials = ids.isEmpty() ? Map.of()
                : assessmentRepository.findByTreatmentIdInAndKind(ids, AssessmentKind.INITIAL).stream()
                        .collect(Collectors.toMap(Assessment::getTreatmentId, a -> a));
        Map<Long, List<Assessment>> reassessments = ids.isEmpty() ? Map.of()
                : assessmentRepository.findByTreatmentIdInAndKind(ids, AssessmentKind.REASSESSMENT).stream()
                        .sorted(Comparator.comparing(Assessment::getAssessedOn)
                                .thenComparing(Assessment::getId))
                        .collect(Collectors.groupingBy(Assessment::getTreatmentId));
        Map<Long, TreatmentPlan> plans = ids.isEmpty() ? Map.of()
                : planRepository.findByTreatmentIdIn(ids).stream()
                        .collect(Collectors.toMap(TreatmentPlan::getTreatmentId, p -> p));
        Map<Long, List<TreatmentGoal>> goals = ids.isEmpty() ? Map.of()
                : goalRepository.findByTreatmentIdInOrderByIdAsc(ids).stream()
                        .collect(Collectors.groupingBy(TreatmentGoal::getTreatmentId));
        Map<Long, List<ProcedureConsent>> consents = ids.isEmpty() ? Map.of()
                : procedureConsentRepository.findByTreatmentIdInOrderByIdAsc(ids).stream()
                        .collect(Collectors.groupingBy(ProcedureConsent::getTreatmentId));
        List<DocumentSection> background = AssessmentDocument.background(backgroundRepository
                .findByClinicalRecordId(record.getId()).map(ClinicalBackground::data).orElse(null));
        return new ClinicalRecordDocument(record.getId(), record.getPatientId(), record.getHabits(),
                record.getPhysicalActivity(), record.getAllergies(), record.getCurrentMedication(),
                record.getPersonalHistory(), record.getSurgicalHistory(), record.getFamilyHistory(),
                record.getCreatedAt(), record.getUpdatedAt(), treatments.stream()
                        .map(t -> treatment(t, assignments.getOrDefault(t.getId(), List.of()),
                                changes.getOrDefault(t.getId(), List.of()),
                                assessment(anamneses.get(t.getId()), initials.get(t.getId()),
                                        reassessments.getOrDefault(t.getId(), List.of()),
                                        plans.get(t.getId()), goals.getOrDefault(t.getId(), List.of()),
                                        consents.getOrDefault(t.getId(), List.of()))))
                        .toList(),
                background, exams(record.getId(), ids));
    }

    /** MEJ-11 (D72): the exams, the most recent first, with their number of files; two reads. */
    private List<DocumentSection> exams(Long recordId, List<Long> treatmentIds) {
        List<Exam> exams = examRepository.findByClinicalRecordIdOrderByExamDateDescIdDesc(recordId);
        if (exams.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> fileCounts = examFileRepository.findInfoByExamIds(exams.stream().map(Exam::getId).toList())
                .stream().collect(Collectors.groupingBy(ExamFileInfo::examId, Collectors.counting()));
        Map<Long, Integer> numbers = new HashMap<>();
        for (int i = 0; i < treatmentIds.size(); i++) {
            numbers.put(treatmentIds.get(i), i + 1);
        }
        return ExamDocument.sections(exams, fileCounts, numbers);
    }

    private static List<DocumentSection> assessment(TreatmentAnamnesis anamnesis, Assessment initial,
            List<Assessment> reassessments, TreatmentPlan plan, List<TreatmentGoal> goals,
            List<ProcedureConsent> consents) {
        return AssessmentDocument.treatment(anamnesis == null ? null : anamnesis.data(),
                anamnesis == null ? List.of() : anamnesis.flagAnswers(),
                initial == null ? null : initial.painMap().orElse(null), initial == null ? null : initial.data(),
                reassessments.stream().map(Assessment::data).toList(),
                plan == null ? null : plan.data(), goals, consents);
    }

    private static TreatmentDocument treatment(Treatment t, List<ResponsibleAssignment> assignments,
            List<TreatmentStatusChange> changes, List<DocumentSection> assessment) {
        // MEJ-13: a treatment in assessment, or abandoned during it, may lack the diagnosis, severity, EVA and sessions
        return new TreatmentDocument(t.getId(), t.getDiagnosis() == null ? null : t.getDiagnosis().getCode(),
                t.getDiagnosis() == null ? null : t.getDiagnosis().getDescription(),
                t.getChiefComplaint(), t.getCurrentIllness(), t.getReferringPhysician(), t.getComplementaryTests(),
                t.getSeverity() == null ? null : t.getSeverity().name(), t.getPainType(), t.getPainLocation(),
                t.getInitialPainScore() == null ? null : (int) t.getInitialPainScore(),
                t.getPainFrequency(), t.getSessionFrequency(), t.getGoal(), t.getPlannedSessions(),
                t.getStatus().name(), t.getStartDate(),
                assignments.stream()
                        .map(a -> new ResponsiblePeriod(a.getPhysiotherapistId(), a.getValidFrom(), a.getValidTo()))
                        .toList(),
                changes.stream()
                        .map(c -> new StatusChangeDocument(c.getPreviousStatus().name(), c.getNewStatus().name(),
                                c.getReason(), c.getUserId(), c.getChangedAt()))
                        .toList(),
                assessment);
    }

}
