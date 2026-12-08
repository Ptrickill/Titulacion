package ec.rehabelite.clinicalrecords.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.clinicalrecords.ActiveTreatment;
import ec.rehabelite.clinicalrecords.PatientTreatment;
import ec.rehabelite.clinicalrecords.RecordedPainMap;
import ec.rehabelite.clinicalrecords.TreatmentFilter;
import ec.rehabelite.clinicalrecords.TreatmentQueryPort;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignment;
import ec.rehabelite.clinicalrecords.domain.Severity;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoalRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlan;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlanRepository;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignmentRepository;
import ec.rehabelite.clinicalrecords.domain.ResponsibleLoad;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentListRow;
import ec.rehabelite.clinicalrecords.domain.TreatmentReportQueries.ReportCriteria;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsent;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsentRepository;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Implements {@link TreatmentQueryPort} for the other modules. */
@Service
@RequiredArgsConstructor
class TreatmentQueryService implements TreatmentQueryPort {

    /** The active treatment first (a patient has at most one), then from the most recent to the oldest. */
    private static final Comparator<Treatment> ACTIVE_THEN_MOST_RECENT = Comparator
            .comparing((Treatment treatment) -> !treatment.isActive())
            .thenComparing(Treatment::getStartDate, Comparator.reverseOrder())
            .thenComparing(Treatment::getId, Comparator.reverseOrder());

    private final TreatmentRepository treatmentRepository;
    private final ResponsibleAssignmentRepository assignmentRepository;
    private final AssessmentRepository assessmentRepository;
    private final ProcedureConsentRepository procedureConsentRepository;
    private final TreatmentPlanRepository planRepository;
    private final TreatmentGoalRepository goalRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<TreatmentSummary> find(Long treatmentId) {
        return treatmentRepository.findSummaryById(treatmentId).map(TreatmentQueryService::summaryOf);
    }

    /** MANDATORY: the lock is only useful while the caller's transaction is still open. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<TreatmentSummary> lockForSessionRegistration(Long treatmentId) {
        return treatmentRepository.findForUpdate(treatmentId).map(TreatmentQueryService::summaryOf);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> currentResponsible(Long treatmentId) {
        return assignmentRepository.findCurrentByTreatmentIds(List.of(treatmentId)).stream()
                .map(ResponsibleAssignment::getPhysiotherapistId)
                .findFirst();
    }

    /** The treatments with their diagnosis, and the current responsible of all of them in one IN query. */
    @Override
    @Transactional(readOnly = true)
    public List<PatientTreatment> findByPatient(Long patientId) {
        List<Treatment> treatments = treatmentRepository.findByPatientId(patientId);
        if (treatments.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> responsibleIds = assignmentRepository
                .findCurrentByTreatmentIds(treatments.stream().map(Treatment::getId).toList())
                .stream()
                .collect(toMap(assignment -> assignment.getTreatment().getId(),
                        ResponsibleAssignment::getPhysiotherapistId));
        return treatments.stream()
                .sorted(ACTIVE_THEN_MOST_RECENT)
                .map(treatment -> new PatientTreatment(treatment.getId(), patientId, treatment.getStatus().name(),
                        treatment.isActive(), treatment.getStartDate(), painScoreOf(treatment),
                        treatment.getPlannedSessions(), diagnosisCodeOf(treatment),
                        diagnosisDescriptionOf(treatment), responsibleIds.get(treatment.getId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> countByStatus(TreatmentFilter filter) {
        Map<TreatmentStatus, Long> found = treatmentRepository.countByStatus(criteriaOf(filter));
        Map<String, Long> counts = new LinkedHashMap<>();
        for (TreatmentStatus status : TreatmentStatus.values()) {
            // MEJ-13: a treatment in assessment is never counted
            if (status != TreatmentStatus.IN_ASSESSMENT) {
                counts.put(status.name(), found.getOrDefault(status, 0L));
            }
        }
        return Collections.unmodifiableMap(counts);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> idsWithStatus(String status) {
        return treatmentRepository.findIdsByStatus(statusOf(status));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PatientTreatment> search(TreatmentFilter filter, Pageable pageable) {
        return treatmentRepository.findReportPage(criteriaOf(filter), pageable)
                .map(TreatmentQueryService::patientTreatmentOf);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientTreatment> list(TreatmentFilter filter) {
        return treatmentRepository.findReportRows(criteriaOf(filter)).stream()
                .map(TreatmentQueryService::patientTreatmentOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> activeLoadByResponsible() {
        return treatmentRepository.countByCurrentResponsible(TreatmentStatus.OPEN).stream()
                .collect(toMap(ResponsibleLoad::physiotherapistId, ResponsibleLoad::treatments));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ActiveTreatment> activeTreatments(Collection<Long> responsibleIds, Pageable pageable) {
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        if (responsibleIds == null) {
            return treatmentRepository.findWithCurrentResponsible(TreatmentStatus.OPEN, unsorted);
        }
        if (responsibleIds.isEmpty()) {
            return Page.empty(unsorted);
        }
        return treatmentRepository.findWithCurrentResponsibleIn(TreatmentStatus.OPEN, responsibleIds, unsorted);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecordedPainMap> initialPainMap(Long treatmentId) {
        return assessmentRepository.findWithPainZones(treatmentId, AssessmentKind.INITIAL)
                .flatMap(assessment -> assessment.painMap()
                        .map(zones -> new RecordedPainMap(assessment.getAssessedOn(), zones)));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> consentedInterventions(Long treatmentId) {
        return procedureConsentRepository.findByTreatmentIdOrderByIdAsc(treatmentId).stream()
                .map(ProcedureConsent::getIntervention)
                .map(Enum::name)
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional(readOnly = true)
    public TreatmentSummaryBasis summaryBasis(Long treatmentId) {
        Optional<Treatment> treatment = treatmentRepository.findById(treatmentId);
        String status = treatment.map(Treatment::getStatus).map(TreatmentQueryService::statusLabel).orElse(null);
        String severity = treatment.map(Treatment::getSeverity).map(TreatmentQueryService::severityLabel)
                .orElse(null);
        Optional<TreatmentPlan> plan = planRepository.findByTreatmentId(treatmentId);
        return new TreatmentSummaryBasis(status, severity, plan.map(p -> p.data().frequencyPerWeek()).orElse(null),
                plan.map(p -> p.plannedInterventions().stream().map(CatalogOption::label).toList()).orElse(List.of()),
                goalRepository.findByTreatmentIdOrderByIdAsc(treatmentId).stream()
                        .map(TreatmentQueryService::goalLine).toList());
    }

    private static String statusLabel(TreatmentStatus status) {
        return switch (status) {
            case IN_ASSESSMENT -> "En valoración";
            case ACTIVE -> "En curso";
            case COMPLETED -> "Finalizado";
            case ABANDONED -> "Abandonado";
        };
    }

    private static String severityLabel(Severity severity) {
        return switch (severity) {
            case MILD -> "Leve";
            case MODERATE -> "Moderada";
            case SEVERE -> "Severa";
        };
    }

    /** HU-16, D98: a custom goal is named as such, never with the text the physiotherapist wrote. */
    private static String goalLine(TreatmentGoal goal) {
        String text = goal.getTemplate() != null ? goal.getTemplate().label() : "Objetivo propio del fisioterapeuta";
        String target = goal.getMetric() == GoalMetric.OTHER || goal.getTargetValue() == null ? ""
                : " · meta " + goal.getTargetValue().stripTrailingZeros().toPlainString() + " ("
                        + goal.getMetric().label() + AssessmentDocument.metricReference(goal.getMetricReference())
                        + ")";
        String status = goal.getStatus() == GoalStatus.ACHIEVED ? "logrado" : goal.getStatus().label().toLowerCase();
        return goal.getTerm().label() + ": " + text + target + " · " + goal.getTargetWeeks() + " semanas · " + status;
    }

    private static ReportCriteria criteriaOf(TreatmentFilter filter) {
        return new ReportCriteria(statusOf(filter.status()), filter.responsibleId(), filter.from(), filter.to());
    }

    private static PatientTreatment patientTreatmentOf(TreatmentListRow row) {
        return new PatientTreatment(row.id(), row.patientId(), row.status().name(),
                row.status() == TreatmentStatus.ACTIVE, row.startDate(),
                row.initialPainScore() == null ? null : (int) row.initialPainScore(), row.plannedSessions(),
                row.diagnosisCode(), row.diagnosisDescription(), row.responsibleId());
    }

    /** Null means every status. */
    private static TreatmentStatus statusOf(String status) {
        return status == null ? null : TreatmentStatus.valueOf(status);
    }

    private static TreatmentSummary summaryOf(Treatment treatment) {
        return new TreatmentSummary(treatment.getId(), treatment.getClinicalRecord().getPatientId(),
                treatment.isActive(), treatment.getStartDate(), painScoreOf(treatment),
                treatment.getPlannedSessions(), diagnosisCodeOf(treatment), diagnosisDescriptionOf(treatment),
                treatment.isInAssessment());
    }

    /** MEJ-13: null until the initial pain map is recorded. */
    private static Integer painScoreOf(Treatment treatment) {
        return treatment.getInitialPainScore() == null ? null : (int) treatment.getInitialPainScore();
    }

    /** MEJ-13: null until "Diagnóstico y plan" is saved. */
    private static String diagnosisCodeOf(Treatment treatment) {
        return treatment.getDiagnosis() == null ? null : treatment.getDiagnosis().getCode();
    }

    private static String diagnosisDescriptionOf(Treatment treatment) {
        return treatment.getDiagnosis() == null ? null : treatment.getDiagnosis().getDescription();
    }

}
