package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.CodedBlock;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.Facts;
import ec.rehabelite.clinicalrecords.application.AssessmentService.AssessmentComparison;
import ec.rehabelite.clinicalrecords.domain.Severity;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackground;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackgroundRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanData;
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesis;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesisRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlan;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlanRepository;
import ec.rehabelite.clinicalrecords.domain.exam.Exam;
import ec.rehabelite.clinicalrecords.domain.exam.ExamRepository;
import ec.rehabelite.clinicalrecords.domain.exam.ExamType;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Reads the coded data of a treatment for an AI summary (HU-16, MEJ-24) and has {@link CodedAssessment} write it. The
 * comparison of the assessments, the progress of the goals and the pending reassessment are the ones of MEJ-10.
 */
@Component
@RequiredArgsConstructor
class SummaryBasisReader {

    private static final TreatmentSummaryBasis UNKNOWN = new TreatmentSummaryBasis(null, null, null, List.of(),
            List.of(), List.of(), List.of(), List.of(), null, List.of(), Facts.NONE);

    private final TreatmentRepository treatmentRepository;
    private final AssessmentService assessmentService;
    private final TreatmentAnamnesisRepository anamnesisRepository;
    private final ClinicalBackgroundRepository backgroundRepository;
    private final TreatmentPlanRepository planRepository;
    private final ExamRepository examRepository;
    private final PatientDirectory patientDirectory;
    private final AppProperties properties;
    private final Clock clock;

    TreatmentSummaryBasis read(Long treatmentId) {
        return treatmentRepository.findSummaryById(treatmentId).map(this::basisOf).orElse(UNKNOWN);
    }

    private TreatmentSummaryBasis basisOf(Treatment treatment) {
        Long treatmentId = treatment.getId();
        Long recordId = treatment.getClinicalRecord().getId();
        LocalDate today = ClinicCalendar.today(clock);
        AssessmentComparison comparison = assessmentService.unauditedComparison(treatmentId);
        BackgroundData background = backgroundRepository.findByClinicalRecordId(recordId)
                .map(ClinicalBackground::data).orElse(null);
        Optional<TreatmentAnamnesis> anamnesis = anamnesisRepository.findByTreatmentId(treatmentId);
        PlanData plan = planRepository.findByTreatmentId(treatmentId).map(TreatmentPlan::data).orElse(null);
        List<String> alerts = alerts(anamnesis, background);

        List<CodedBlock> profile = new ArrayList<>();
        patientDirectory.findProfile(treatment.getClinicalRecord().getPatientId()).ifPresent(patient ->
                profile.add(new CodedBlock("Paciente",
                        CodedAssessment.patient(patient.ageOn(today), patient.sex()))));
        profile.add(new CodedBlock("Antecedentes", CodedAssessment.background(background)));
        profile.add(new CodedBlock("Anamnesis",
                CodedAssessment.anamnesis(anamnesis.map(TreatmentAnamnesis::data).orElse(null))));
        profile.add(new CodedBlock("Alertas", alerts.isEmpty() ? List.of("Ninguna registrada") : alerts));

        ReassessmentStatus reassessment = comparison.reassessment();
        return new TreatmentSummaryBasis(statusLabel(treatment.getStatus()), severityLabel(treatment.getSeverity()),
                plan == null ? null : plan.frequencyPerWeek(),
                plan == null ? List.of() : plan.interventions().stream().map(CatalogOption::label).toList(),
                plan == null ? List.of() : plan.icfItems().stream().map(CatalogOption::label).toList(),
                comparison.goals().stream().filter(goal -> goal.getTemplate() != null)
                        .map(goal -> CodedAssessment.goal(goal, comparison.progress().get(goal.getId()))).toList(),
                profile,
                CodedAssessment.assessments(comparison.assessments(), treatment.getStartDate(),
                        this::minimalImportantChange),
                CodedAssessment.reassessment(reassessment, treatment.isActive()),
                examTypes(recordId, treatmentId),
                new Facts(comparison.currentPainScore(),
                        (int) comparison.goals().stream().filter(g -> g.getStatus() == GoalStatus.ACHIEVED).count(),
                        comparison.goals().size(), reassessment.due(), reassessment.sinceLastAssessment(),
                        reassessment.every(), alerts));
    }

    /** The red flags and the contraindications answered Yes; never a yellow flag. */
    private static List<String> alerts(Optional<TreatmentAnamnesis> anamnesis, BackgroundData background) {
        List<String> alerts = new ArrayList<>();
        anamnesis.ifPresent(a -> a.positiveRedFlags().forEach(flag -> alerts.add("Bandera roja: " + flag.label())));
        if (background != null) {
            background.contraindications().stream().map(Contraindication::label)
                    .forEach(label -> alerts.add("Contraindicación: " + label));
        }
        return alerts;
    }

    /**
     * The types of the exams of the treatment and of the ones of the record without a treatment, in the order of the
     * catalog. Not how many: the privacy notice names only the types.
     */
    private List<String> examTypes(Long recordId, Long treatmentId) {
        return examRepository.findByClinicalRecordIdOrderByExamDateDescIdDesc(recordId).stream()
                .filter(exam -> exam.getTreatmentId() == null || exam.getTreatmentId().equals(treatmentId))
                .map(Exam::getType).distinct().sorted().map(ExamType::label).toList();
    }

    private BigDecimal minimalImportantChange(FunctionalScale scale) {
        return switch (scale) {
            case QUICK_DASH -> properties.assessments().quickDashMinimalImportantChange();
            case LEFS -> properties.assessments().lefsMinimalImportantChange();
            default -> null;
        };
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
            case null -> null;
            case MILD -> "Leve";
            case MODERATE -> "Moderada";
            case SEVERE -> "Severa";
        };
    }

}
