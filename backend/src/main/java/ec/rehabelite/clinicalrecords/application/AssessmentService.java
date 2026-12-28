package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.TreatmentSessionFacts;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecord;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.Icd10Diagnosis;
import ec.rehabelite.clinicalrecords.domain.Icd10DiagnosisRepository;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignment;
import ec.rehabelite.clinicalrecords.domain.ResponsibleAssignmentRepository;
import ec.rehabelite.clinicalrecords.domain.Severity;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatusChangeRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackground;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackgroundRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.GoalData;
import ec.rehabelite.clinicalrecords.domain.assessment.GoalProgress;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanData;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsent;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesis;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesisRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoalRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlan;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlanRepository;
import ec.rehabelite.patients.PatientCard;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The structured physiotherapy assessment of a treatment (MEJ-08): the whole page in one read (audited as READ
 * Treatment) and the save of each tab. Only a physiotherapist reaches it (the role rules). Saving needs an open
 * treatment (ACTIVE or, since MEJ-13, IN_ASSESSMENT) and a patient that may receive care (MEJ-06); the same data
 * changes and audits nothing, a real change is audited as CREATE or UPDATE of its part. The number of statements of
 * the read does not depend on how much was recorded.
 * <p>
 * MEJ-13: "Diagnóstico y plan" sets the ICD-10 diagnosis and the severity of the treatment, the initial pain map sets
 * its initial EVA, and once it has both with the planned sessions, a treatment IN_ASSESSMENT becomes ACTIVE (D85).
 */
@Service
@RequiredArgsConstructor
public class AssessmentService {

    static final String BACKGROUND_ENTITY = "ClinicalBackground";
    static final String ANAMNESIS_ENTITY = "Anamnesis";
    static final String ASSESSMENT_ENTITY = "Assessment";
    static final String PLAN_ENTITY = "TreatmentPlan";
    static final String GOAL_ENTITY = "TreatmentGoal";
    static final String PROCEDURE_CONSENT_ENTITY = "ProcedureConsent";
    static final String TREATMENT_NOT_FOUND = "El tratamiento no existe.";
    static final String GOAL_NOT_FOUND = "El objetivo no existe en este tratamiento.";
    static final String NOT_ACTIVE = "Solo se edita la valoración de un tratamiento activo o en valoración.";
    static final String REASSESSMENT_NEEDS_ACTIVE = "Solo se reevalúa un tratamiento activo.";
    static final String FUTURE_DATE = "La fecha no puede ser posterior a hoy.";
    static final String CONSENT_EXISTS = "Ya se registró el consentimiento de esa intervención en este tratamiento.";
    static final String EMPTY_REASSESSMENT = "Registre al menos una medición o una escala en la reevaluación.";

    private static final Logger log = LoggerFactory.getLogger(AssessmentService.class);

    private final TreatmentRepository treatmentRepository;
    private final TreatmentStatusChangeRepository statusChangeRepository;
    private final Icd10DiagnosisRepository diagnosisRepository;
    private final ClinicalRecordRepository recordRepository;
    private final ResponsibleAssignmentRepository assignmentRepository;
    private final ClinicalBackgroundRepository backgroundRepository;
    private final TreatmentAnamnesisRepository anamnesisRepository;
    private final AssessmentRepository assessmentRepository;
    private final TreatmentPlanRepository planRepository;
    private final TreatmentGoalRepository goalRepository;
    private final ProcedureConsentRepository procedureConsentRepository;
    private final PatientDirectory patientDirectory;
    private final PatientConsents patientConsents;
    private final StaffDirectory staffDirectory;
    private final TreatmentSessionFacts sessionFacts;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final AppProperties properties;
    private final Clock clock;

    /**
     * Everything the assessment page shows, read inside the transaction (the parts not recorded yet are null).
     *
     * @param responsibleId    the current responsible physiotherapist, or null
     * @param currentPainScore the EVA of the last completed session, or the initial one; null without either
     * @param initialPainMap   the zones of the pain map of the initial assessment (MEJ-09), empty when nothing hurts,
     *                         or null when it was not recorded
     * @param userNames        names of the responsible and of whoever recorded a procedure consent, by user id
     * @param editBlocked      why the page is read-only (an inactive treatment, a patient without consent or
     *                         blocked), or null when it can be edited
     * @param reassessment     MEJ-10: when the next reassessment is due
     */
    public record AssessmentPage(Treatment treatment, ClinicalRecord record, PatientCard patient, LocalDate today,
            Long responsibleId, Integer currentPainScore, BackgroundData background, AnamnesisData anamnesis,
            List<FlagAnswer> flags, ExaminationData initialAssessment, List<PainZone> initialPainMap, PlanData plan,
            List<TreatmentGoal> goals,
            List<ProcedureConsent> procedureConsents, Map<Long, String> userNames, String editBlocked,
            ReassessmentStatus reassessment) {

        public String nameOf(Long userId) {
            return userId == null ? null : userNames.get(userId);
        }
    }

    /**
     * The whole assessment of the treatment, audited as READ Treatment.
     *
     * @throws ResourceNotFoundException if the treatment does not exist (not audited)
     */
    @Transactional
    public AssessmentPage page(Long treatmentId) {
        Treatment treatment = treatmentRepository.findSummaryById(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
        ClinicalRecord record = treatment.getClinicalRecord();
        PatientCard patient = patientDirectory.find(record.getPatientId())
                .orElseThrow(() -> new ResourceNotFoundException(ClinicalRecordService.PATIENT_NOT_FOUND));
        Long responsibleId = assignmentRepository.findCurrentByTreatmentIds(List.of(treatmentId)).stream()
                .findFirst()
                .map(ResponsibleAssignment::getPhysiotherapistId)
                .orElse(null);
        Integer currentPainScore = currentPainScore(treatment);
        List<ProcedureConsent> consents = procedureConsentRepository.findByTreatmentIdOrderByIdAsc(treatmentId);
        Set<Long> userIds = new HashSet<>();
        if (responsibleId != null) {
            userIds.add(responsibleId);
        }
        consents.forEach(consent -> userIds.add(consent.getRecordedBy()));

        Optional<TreatmentAnamnesis> anamnesis = anamnesisRepository.findByTreatmentId(treatmentId);
        Optional<Assessment> initial = assessmentRepository.findByTreatmentIdAndKind(treatmentId,
                AssessmentKind.INITIAL);
        Optional<PlanData> plan = planRepository.findByTreatmentId(treatmentId).map(TreatmentPlan::data);

        AssessmentPage page = new AssessmentPage(treatment, record, patient, ClinicCalendar.today(clock),
                responsibleId, currentPainScore,
                backgroundRepository.findByClinicalRecordId(record.getId()).map(ClinicalBackground::data)
                        .orElse(null),
                anamnesis.map(TreatmentAnamnesis::data).orElse(null),
                anamnesis.map(TreatmentAnamnesis::flagAnswers).orElse(List.of()),
                initial.map(Assessment::data).orElse(null),
                initial.flatMap(Assessment::painMap).orElse(null),
                plan.orElse(null),
                goalRepository.findByTreatmentIdOrderByIdAsc(treatmentId), consents,
                userIds.isEmpty() ? Map.of() : staffDirectory.fullNames(userIds),
                editBlocked(treatment, record.getPatientId()),
                reassessmentStatus(treatment, plan.orElse(null)));
        auditLogService.record(AuditAction.READ, ClinicalRecordService.TREATMENT_ENTITY, treatmentId);
        log.debug("Assessment read treatmentId={}", treatmentId);
        return page;
    }

    /**
     * Replaces the medical history of the patient ("Antecedentes"), audited as CREATE or UPDATE ClinicalBackground.
     *
     * @throws ResourceNotFoundException if the patient does not exist or has no clinical record
     * @throws BusinessRuleException if the patient may not receive care
     */
    @Transactional
    public BackgroundData saveBackground(Long patientId, BackgroundData data) {
        ClinicalRecord record = recordRepository.findByPatientId(patientId).orElseThrow(() ->
                new ResourceNotFoundException(patientDirectory.find(patientId).isEmpty()
                        ? ClinicalRecordService.PATIENT_NOT_FOUND
                        : ClinicalRecordService.PATIENT_WITHOUT_CLINICAL_RECORD));
        patientConsents.checkCareAllowed(patientId);
        Long userId = currentUserId();
        Instant now = clock.instant();
        Optional<ClinicalBackground> existing = backgroundRepository.findByClinicalRecordId(record.getId());
        if (existing.isEmpty()) {
            ClinicalBackground created = backgroundRepository.save(
                    ClinicalBackground.create(record.getId(), data, userId, now));
            audit(AuditAction.CREATE, BACKGROUND_ENTITY, created.getId());
            return created.data();
        }
        ClinicalBackground background = existing.get();
        if (background.update(data, userId, now)) {
            audit(AuditAction.UPDATE, BACKGROUND_ENTITY, background.getId());
        }
        return background.data();
    }

    /** The anamnesis as saved: the chief complaint, the anamnesis and the flags. */
    public record SavedAnamnesis(String chiefComplaint, AnamnesisData anamnesis, List<FlagAnswer> flags) {
    }

    /**
     * Saves the anamnesis and the chief complaint of the treatment. Audited as CREATE or UPDATE Anamnesis, and UPDATE
     * Treatment when the chief complaint changes.
     */
    @Transactional
    public SavedAnamnesis saveAnamnesis(Long treatmentId, String chiefComplaint, AnamnesisData data) {
        Treatment treatment = editableTreatment(treatmentId);
        Long userId = currentUserId();
        Instant now = clock.instant();
        if (treatment.changeChiefComplaint(chiefComplaint, userId, now)) {
            audit(AuditAction.UPDATE, ClinicalRecordService.TREATMENT_ENTITY, treatmentId);
        }
        Optional<TreatmentAnamnesis> existing = anamnesisRepository.findByTreatmentId(treatmentId);
        TreatmentAnamnesis anamnesis = existing.orElseGet(() -> TreatmentAnamnesis.start(treatmentId, userId, now));
        boolean changed = anamnesis.update(data, userId, now);
        auditAnamnesis(existing.isEmpty(), changed, anamnesis);
        return new SavedAnamnesis(treatment.getChiefComplaint(), anamnesis.data(), anamnesis.flagAnswers());
    }

    /** Saves the red and yellow flags of the treatment, audited as CREATE or UPDATE Anamnesis. */
    @Transactional
    public SavedAnamnesis saveFlags(Long treatmentId, List<FlagAnswer> answers) {
        Treatment treatment = editableTreatment(treatmentId);
        Long userId = currentUserId();
        Instant now = clock.instant();
        Optional<TreatmentAnamnesis> existing = anamnesisRepository.findByTreatmentId(treatmentId);
        TreatmentAnamnesis anamnesis = existing.orElseGet(() -> TreatmentAnamnesis.start(treatmentId, userId, now));
        boolean changed = anamnesis.updateFlags(answers, userId, now);
        auditAnamnesis(existing.isEmpty(), changed, anamnesis);
        return new SavedAnamnesis(treatment.getChiefComplaint(), anamnesis.data(), anamnesis.flagAnswers());
    }

    /**
     * Saves the initial assessment of the treatment (physical examination and scales), audited as CREATE or UPDATE
     * Assessment.
     *
     * @throws InvalidRequestException if a date is after today
     */
    @Transactional
    public ExaminationData saveInitialAssessment(Long treatmentId, ExaminationData data) {
        editableTreatment(treatmentId);
        LocalDate today = ClinicCalendar.today(clock);
        if (data.assessedOn().isAfter(today)
                || data.scales().stream().map(ScaleData::scoredOn).anyMatch(day -> day.isAfter(today))) {
            throw new InvalidRequestException(FUTURE_DATE);
        }
        Long userId = currentUserId();
        Instant now = clock.instant();
        Optional<Assessment> existing = assessmentRepository.findByTreatmentIdAndKind(treatmentId,
                AssessmentKind.INITIAL);
        if (existing.isEmpty()) {
            Assessment created = assessmentRepository.save(Assessment.create(treatmentId, AssessmentKind.INITIAL,
                    data, completedSessions(treatmentId), userId, now));
            audit(AuditAction.CREATE, ASSESSMENT_ENTITY, created.getId());
            return created.data();
        }
        Assessment assessment = existing.get();
        if (assessment.update(data, userId, now)) {
            audit(AuditAction.UPDATE, ASSESSMENT_ENTITY, assessment.getId());
        }
        return assessment.data();
    }

    /**
     * Saves the pain map of the initial assessment (MEJ-09): its painful zones, or none when nothing hurts. Without an
     * initial assessment yet, starts it today. Audited as CREATE or UPDATE Assessment; the same zones change nothing.
     *
     * @throws InvalidRequestException if a zone repeats
     */
    @Transactional
    public List<PainZone> saveInitialPainMap(Long treatmentId, List<PainZone> zones) {
        Treatment treatment = editableTreatment(treatmentId);
        Long userId = currentUserId();
        Instant now = clock.instant();
        Optional<Assessment> existing = assessmentRepository.findByTreatmentIdAndKind(treatmentId,
                AssessmentKind.INITIAL);
        List<PainZone> saved;
        if (existing.isEmpty()) {
            Assessment created = assessmentRepository.save(Assessment.startWithPainMap(treatmentId,
                    AssessmentKind.INITIAL, ClinicCalendar.today(clock), zones, completedSessions(treatmentId),
                    userId, now));
            audit(AuditAction.CREATE, ASSESSMENT_ENTITY, created.getId());
            saved = created.painMap().orElseThrow();
        } else {
            Assessment assessment = existing.get();
            if (assessment.updatePainMap(zones, userId, now)) {
                audit(AuditAction.UPDATE, ASSESSMENT_ENTITY, assessment.getId());
            }
            saved = assessment.painMap().orElseThrow();
        }
        // MEJ-13 (D84): the initial EVA is the highest intensity of the map, 0 when nothing hurts
        int initialPainScore = saved.stream().mapToInt(PainZone::intensity).max().orElse(0);
        if (treatment.changeInitialPainScore(initialPainScore, userId, now)) {
            audit(AuditAction.UPDATE, ClinicalRecordService.TREATMENT_ENTITY, treatmentId);
        }
        completeAssessmentIfReady(treatment, userId, now);
        return saved;
    }

    /**
     * The initial assessment and the reassessments of a treatment (MEJ-10), with the current EVA, the reassessment due
     * and how far each goal is.
     *
     * @param assessments in chronological order, the initial one first
     * @param progress    how far each goal is, by goal id
     */
    public record AssessmentComparison(Treatment treatment, List<Assessment> assessments, List<TreatmentGoal> goals,
            Map<Long, GoalProgress> progress, Integer currentPainScore, ReassessmentStatus reassessment) {
    }

    /**
     * Records a reassessment (MEJ-10, D65): the goniometry, the strength and the scales again, with the completed
     * sessions of the treatment now, which restarts the count of the next one. The goals the physiotherapist confirms
     * become achieved today. Audited as CREATE Assessment and UPDATE TreatmentGoal for each goal that changes.
     *
     * @throws InvalidRequestException if it measures nothing or a date is after today
     * @throws ResourceNotFoundException if the treatment or a goal does not exist in it
     * @throws BusinessRuleException if the treatment is not active or the patient may not receive care
     */
    @Transactional
    public AssessmentComparison reassess(Long treatmentId, ExaminationData data, Collection<Long> achievedGoalIds) {
        if (!editableTreatment(treatmentId).isActive()) {
            throw new BusinessRuleException(REASSESSMENT_NEEDS_ACTIVE);
        }
        if (data.rom().isEmpty() && data.strength().isEmpty() && data.scales().isEmpty()) {
            throw new InvalidRequestException(EMPTY_REASSESSMENT);
        }
        LocalDate today = ClinicCalendar.today(clock);
        if (data.assessedOn().isAfter(today)
                || data.scales().stream().map(ScaleData::scoredOn).anyMatch(day -> day.isAfter(today))) {
            throw new InvalidRequestException(FUTURE_DATE);
        }
        Long userId = currentUserId();
        Instant now = clock.instant();
        Map<Long, TreatmentGoal> goals = new LinkedHashMap<>();
        goalRepository.findByTreatmentIdOrderByIdAsc(treatmentId).forEach(goal -> goals.put(goal.getId(), goal));
        for (Long goalId : Set.copyOf(achievedGoalIds)) {
            TreatmentGoal goal = goals.get(goalId);
            if (goal == null) {
                throw new ResourceNotFoundException(GOAL_NOT_FOUND);
            }
            if (goal.update(goal.data(), GoalStatus.ACHIEVED, today, userId, now)) {
                audit(AuditAction.UPDATE, GOAL_ENTITY, goal.getId());
            }
        }
        Assessment created = assessmentRepository.save(Assessment.create(treatmentId, AssessmentKind.REASSESSMENT,
                data, completedSessions(treatmentId), userId, now));
        audit(AuditAction.CREATE, ASSESSMENT_ENTITY, created.getId());
        return comparisonOf(treatmentRepository.findSummaryById(treatmentId).orElseThrow());
    }

    /**
     * The initial assessment and the reassessments of the treatment to compare them (MEJ-10), audited as READ
     * Treatment.
     *
     * @throws ResourceNotFoundException if the treatment does not exist (not audited)
     */
    @Transactional
    public AssessmentComparison comparison(Long treatmentId) {
        Treatment treatment = treatmentRepository.findSummaryById(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
        AssessmentComparison comparison = comparisonOf(treatment);
        auditLogService.record(AuditAction.READ, ClinicalRecordService.TREATMENT_ENTITY, treatmentId);
        return comparison;
    }

    /** The same comparison for an AI summary (MEJ-24), not audited here: the caller audits its read. */
    @Transactional(readOnly = true)
    public AssessmentComparison unauditedComparison(Long treatmentId) {
        return comparisonOf(treatmentRepository.findSummaryById(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND)));
    }

    private AssessmentComparison comparisonOf(Treatment treatment) {
        Long treatmentId = treatment.getId();
        List<Assessment> assessments = assessmentRepository.findByTreatmentIdOrderByAssessedOnAscIdAsc(treatmentId);
        List<ExaminationData> examinations = assessments.stream().map(Assessment::data).toList();
        Integer currentPainScore = currentPainScore(treatment);
        List<TreatmentGoal> goals = goalRepository.findByTreatmentIdOrderByIdAsc(treatmentId);
        Map<Long, GoalProgress> progress = new LinkedHashMap<>();
        goals.forEach(goal -> progress.put(goal.getId(), GoalProgress.of(goal, examinations, currentPainScore)));
        PlanData plan = planRepository.findByTreatmentId(treatmentId).map(TreatmentPlan::data).orElse(null);
        return new AssessmentComparison(treatment, assessments, goals, progress, currentPainScore,
                reassessmentStatus(treatment, plan));
    }

    /** When the next reassessment of the treatment is due (MEJ-10). */
    private ReassessmentStatus reassessmentStatus(Treatment treatment, PlanData plan) {
        Optional<Assessment> last = assessmentRepository.findFirstByTreatmentIdOrderByAssessedOnDescIdDesc(
                treatment.getId());
        return ReassessmentStatus.of(treatment.isActive(), plan == null ? null : plan.reassessmentEvery(),
                properties.assessments().reassessmentEvery(), sessionFacts.completedSessions(treatment.getId()),
                last.map(Assessment::getCompletedSessionsAt).orElse(null),
                last.map(Assessment::getAssessedOn).orElse(null));
    }

    private int completedSessions(Long treatmentId) {
        return (int) sessionFacts.completedSessions(treatmentId);
    }

    /** The EVA of the last completed session, or the initial one; null without either (MEJ-13). */
    private Integer currentPainScore(Treatment treatment) {
        return sessionFacts.latestCompletedPainScore(treatment.getId()).map(Integer::valueOf)
                .orElse(treatment.getInitialPainScore() == null ? null : (int) treatment.getInitialPainScore());
    }

    /**
     * MEJ-13 (D85): a treatment IN_ASSESSMENT with its diagnosis, severity, initial EVA and planned sessions becomes
     * ACTIVE; the change is kept as history and audited as STATUS_CHANGE Treatment.
     */
    private void completeAssessmentIfReady(Treatment treatment, Long userId, Instant now) {
        treatment.completeAssessmentIfReady(userId, now).ifPresent(change -> {
            statusChangeRepository.save(change);
            auditLogService.record(AuditAction.STATUS_CHANGE, ClinicalRecordService.TREATMENT_ENTITY,
                    treatment.getId());
            log.info("Assessment completed treatmentId={} statusChangeId={} changedBy={}", treatment.getId(),
                    change.getId(), userId);
        });
    }

    /** The plan as saved, with the treatment it belongs to (its diagnosis, severity, sessions and status). */
    public record SavedPlan(Treatment treatment, PlanData plan) {
    }

    /**
     * Saves "Diagnóstico y plan": the ICD-10 diagnosis and the severity of the treatment (MEJ-13), its estimated number
     * of sessions and the plan. Audited as CREATE or UPDATE TreatmentPlan, and UPDATE Treatment when the diagnosis,
     * the severity or the sessions change. A treatment IN_ASSESSMENT may become ACTIVE (D85).
     *
     * @throws BusinessRuleException if the diagnosis is not in the catalog
     */
    @Transactional
    public SavedPlan savePlan(Long treatmentId, String diagnosisCode, Severity severity, int plannedSessions,
            PlanData data) {
        Treatment treatment = editableTreatment(treatmentId);
        String code = diagnosisCode == null ? "" : diagnosisCode.strip().toUpperCase(Locale.ROOT);
        Icd10Diagnosis diagnosis = diagnosisRepository.findById(code)
                .orElseThrow(() -> new BusinessRuleException(ClinicalRecordService.DIAGNOSIS_NOT_FOUND));
        if (!diagnosis.isSelectable() && !keepsTheCurrentDiagnosis(treatment, code)) {
            throw new BusinessRuleException(ClinicalRecordService.DIAGNOSIS_NOT_SELECTABLE);
        }
        Long userId = currentUserId();
        Instant now = clock.instant();
        boolean diagnosisChanged = treatment.changeDiagnosis(diagnosis, severity, userId, now);
        boolean sessionsChanged = treatment.changePlannedSessions(plannedSessions, userId, now);
        if (diagnosisChanged || sessionsChanged) {
            audit(AuditAction.UPDATE, ClinicalRecordService.TREATMENT_ENTITY, treatmentId);
        }
        Optional<TreatmentPlan> existing = planRepository.findByTreatmentId(treatmentId);
        PlanData saved;
        if (existing.isEmpty()) {
            TreatmentPlan created = planRepository.save(TreatmentPlan.create(treatmentId, data, userId, now));
            audit(AuditAction.CREATE, PLAN_ENTITY, created.getId());
            saved = created.data();
        } else {
            TreatmentPlan plan = existing.get();
            if (plan.update(data, userId, now)) {
                audit(AuditAction.UPDATE, PLAN_ENTITY, plan.getId());
            }
            saved = plan.data();
        }
        completeAssessmentIfReady(treatment, userId, now);
        return new SavedPlan(treatment, saved);
    }

    /** Adds a SMART goal to the treatment, audited as CREATE TreatmentGoal. */
    @Transactional
    public TreatmentGoal addGoal(Long treatmentId, GoalData data) {
        editableTreatment(treatmentId);
        TreatmentGoal goal = goalRepository.save(TreatmentGoal.create(treatmentId, data, currentUserId(),
                clock.instant()));
        audit(AuditAction.CREATE, GOAL_ENTITY, goal.getId());
        return goal;
    }

    /**
     * Replaces a goal and its status (achieved today, or in progress again), audited as UPDATE TreatmentGoal.
     *
     * @throws ResourceNotFoundException if the goal is not of the treatment
     */
    @Transactional
    public TreatmentGoal updateGoal(Long treatmentId, Long goalId, GoalData data, GoalStatus status) {
        editableTreatment(treatmentId);
        TreatmentGoal goal = goalRepository.findById(goalId)
                .filter(candidate -> candidate.getTreatmentId().equals(treatmentId))
                .orElseThrow(() -> new ResourceNotFoundException(GOAL_NOT_FOUND));
        if (goal.update(data, status, ClinicCalendar.today(clock), currentUserId(), clock.instant())) {
            audit(AuditAction.UPDATE, GOAL_ENTITY, goal.getId());
        }
        return goal;
    }

    /**
     * Records the clinical consent of the patient to an invasive intervention, audited as CREATE ProcedureConsent.
     *
     * @throws InvalidRequestException if the intervention is not invasive or the day is after today
     * @throws BusinessRuleException if it was already recorded for the treatment
     */
    @Transactional
    public ProcedureConsent recordProcedureConsent(Long treatmentId, Intervention intervention,
            LocalDate consentedOn) {
        editableTreatment(treatmentId);
        if (consentedOn.isAfter(ClinicCalendar.today(clock))) {
            throw new InvalidRequestException(FUTURE_DATE);
        }
        if (procedureConsentRepository.existsByTreatmentIdAndIntervention(treatmentId, intervention)) {
            throw new BusinessRuleException(CONSENT_EXISTS);
        }
        ProcedureConsent consent = procedureConsentRepository.save(ProcedureConsent.record(treatmentId, intervention,
                consentedOn, currentUserId(), clock.instant()));
        audit(AuditAction.CREATE, PROCEDURE_CONSENT_ENTITY, consent.getId());
        return consent;
    }

    /**
     * The treatment locked for the change, if it may be edited.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws BusinessRuleException if it is not open (active or in assessment) or the patient may not receive care
     */
    private Treatment editableTreatment(Long treatmentId) {
        Treatment treatment = treatmentRepository.findForUpdate(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
        if (!treatment.isOpen()) {
            throw new BusinessRuleException(NOT_ACTIVE);
        }
        patientConsents.checkCareAllowed(treatment.getClinicalRecord().getPatientId());
        return treatment;
    }

    private String editBlocked(Treatment treatment, Long patientId) {
        if (!treatment.isOpen()) {
            return NOT_ACTIVE;
        }
        return patientConsents.careDenial(patientId).orElse(null);
    }

    /** A new anamnesis is saved and audited as CREATE; an existing one that changed, as UPDATE. */
    private void auditAnamnesis(boolean created, boolean changed, TreatmentAnamnesis anamnesis) {
        if (created) {
            anamnesisRepository.save(anamnesis);
            audit(AuditAction.CREATE, ANAMNESIS_ENTITY, anamnesis.getId());
        } else if (changed) {
            audit(AuditAction.UPDATE, ANAMNESIS_ENTITY, anamnesis.getId());
        }
    }

    private void audit(AuditAction action, String entity, Long id) {
        auditLogService.record(action, entity, id);
        log.info("Assessment changed action={} entity={} id={}", action, entity, id);
    }

    private Long currentUserId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("The assessment needs an authenticated user"));
    }

    /** MEJ-23 (D166): a code saved before it stopped being selectable can be kept, never chosen again. */
    private static boolean keepsTheCurrentDiagnosis(Treatment treatment, String code) {
        return treatment.getDiagnosis() != null && code.equals(treatment.getDiagnosis().getCode());
    }

}
