package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.application.AssessmentService.AssessmentComparison;
import ec.rehabelite.clinicalrecords.application.AssessmentService.AssessmentPage;
import ec.rehabelite.clinicalrecords.application.AssessmentService.SavedAnamnesis;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecord;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanData;
import ec.rehabelite.clinicalrecords.domain.assessment.GoalProgress;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsent;
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.RomEvaluation;
import ec.rehabelite.clinicalrecords.domain.assessment.ScaleReading;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AlertsResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AnamnesisResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AssessmentPointResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AssessmentResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.BackgroundResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.BandResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ComparisonResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ConditionResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ExaminationResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.FactorResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.FlagResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.GoalProgressResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.GoalResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.HeaderResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.Labeled;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.LegacyNoteResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.MedicationResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.PainZoneResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.PlanResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ProcedureConsentResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ReassessmentResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.RomEvaluationResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.RomResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ScaleResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.SpecialTestResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.StrengthResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.SurgeryResponse;
import ec.rehabelite.shared.config.AppProperties;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Maps the structured assessment (MEJ-08) to its responses, with the calculated values. */
@Component
@RequiredArgsConstructor
class AssessmentWebMapper {

    private final AppProperties properties;

    AssessmentResponse toResponse(AssessmentPage page) {
        Treatment treatment = page.treatment();
        BackgroundData background = page.background();
        List<ClinicalFlag> redFlags = page.flags().stream().filter(FlagAnswer::positive).map(FlagAnswer::flag)
                .filter(ClinicalFlag::isRed).toList();
        List<Contraindication> contraindications = background == null ? List.of()
                : List.copyOf(background.contraindications());
        HeaderResponse header = new HeaderResponse(page.patient().id(), page.patient().firstName(),
                page.patient().lastName(), page.patient().nationalId(), page.patient().identification(),
                page.patient().ageOn(page.today()),
                treatment.getId(), page.record().getId(), treatment.getStatus().name(), treatment.isActive(),
                treatment.getStartDate(), diagnosisCode(treatment), diagnosisDescription(treatment),
                severity(treatment), treatment.getChiefComplaint(), painScore(treatment),
                page.currentPainScore(), treatment.getPlannedSessions(), page.nameOf(page.responsibleId()),
                new AlertsResponse(background == null ? null : background.hasAllergies(),
                        background == null ? null : background.allergyDetails(),
                        redFlags.stream().map(AssessmentWebMapper::labeled).toList(),
                        contraindications.stream().map(c -> new Labeled(c.name(), c.label())).toList(),
                        !redFlags.isEmpty()),
                missingToStart(treatment, page.plan() != null));
        return new AssessmentResponse(header, page.editBlocked(),
                background == null ? null : toResponse(background),
                toResponse(treatment.getChiefComplaint(), page.anamnesis()),
                flags(page.flags()),
                page.initialAssessment() == null ? null : toResponse(page.initialAssessment()),
                page.initialPainMap() == null ? null : PainZoneResponse.of(page.initialPainMap()),
                toResponse(treatment, page.plan()),
                page.goals().stream().map(AssessmentWebMapper::toResponse).toList(),
                page.procedureConsents().stream()
                        .map(consent -> toResponse(consent, page.nameOf(consent.getRecordedBy()))).toList(),
                legacyNotes(page.record(), treatment), toResponse(page.reassessment()));
    }

    static ReassessmentResponse toResponse(ReassessmentStatus status) {
        return new ReassessmentResponse(status.every(), status.completedSessions(), status.sinceLastAssessment(),
                status.lastAssessedOn(), status.due());
    }

    /** The comparison of the assessments (MEJ-10): the scales without bands with their change from the initial one. */
    ComparisonResponse toResponse(AssessmentComparison comparison) {
        Treatment treatment = comparison.treatment();
        ExaminationData initial = comparison.assessments().stream()
                .filter(assessment -> assessment.getKind() == AssessmentKind.INITIAL)
                .findFirst().map(Assessment::data).orElse(null);
        List<AssessmentPointResponse> points = comparison.assessments().stream()
                .map(assessment -> new AssessmentPointResponse(assessment.getId(), assessment.getKind().name(),
                        assessment.getAssessedOn(), assessment.getCompletedSessionsAt(),
                        toResponse(assessment.data(),
                                assessment.getKind() == AssessmentKind.INITIAL ? null : initial)))
                .toList();
        List<GoalProgressResponse> goals = comparison.goals().stream()
                .map(goal -> {
                    GoalProgress progress = comparison.progress().get(goal.getId());
                    return new GoalProgressResponse(toResponse(goal), progress.currentValue(), progress.reached());
                })
                .toList();
        return new ComparisonResponse(treatment.getId(), treatment.isActive(), comparison.currentPainScore(),
                toResponse(comparison.reassessment()), points, goals);
    }

    BackgroundResponse toResponse(BackgroundData data) {
        return new BackgroundResponse(name(data.physicalActivity()), name(data.smoking()), name(data.sleepQuality()),
                name(data.workDemand()), data.hasAllergies(), data.allergyDetails(), data.pacemaker(),
                data.pregnancy(), data.metalImplants(), data.activeCancer(), data.impairedSensation(),
                data.anticoagulation(), data.deepVeinThrombosis(), data.epilepsy(), data.note(),
                data.conditions().stream().map(c -> new ConditionResponse(c.kind().name(), c.condition().name(),
                        c.otherText())).toList(),
                data.surgeries().stream().map(s -> new SurgeryResponse(s.description(), s.year())).toList(),
                data.medications().stream().map(m -> new MedicationResponse(m.name(), m.dosage())).toList());
    }

    AnamnesisResponse toResponse(SavedAnamnesis saved) {
        return toResponse(saved.chiefComplaint(), saved.anamnesis());
    }

    List<FlagResponse> flags(List<FlagAnswer> answers) {
        return answers.stream().map(answer -> new FlagResponse(answer.flag().name(), answer.flag().group().name(),
                answer.positive())).toList();
    }

    ExaminationResponse toResponse(ExaminationData data) {
        return toResponse(data, null);
    }

    /** With the initial assessment, a scale also reads its change from the initial score (MEJ-10). */
    private ExaminationResponse toResponse(ExaminationData data, ExaminationData initial) {
        return new ExaminationResponse(data.assessedOn(),
                data.findings().stream().map(Enum::name).toList(), data.postureNote(), data.palpationNote(),
                data.rom().stream().map(AssessmentWebMapper::toResponse).toList(),
                data.strength().stream().map(s -> new StrengthResponse(s.muscleGroup().name(), s.side().name(),
                        s.grade())).toList(),
                data.specialTests().stream().map(t -> new SpecialTestResponse(t.test().name(), t.side().name(),
                        t.result().name())).toList(),
                data.scales().stream().map(scale -> toResponse(scale, initialScore(initial, scale))).toList());
    }

    private static BigDecimal initialScore(ExaminationData initial, ScaleData scale) {
        if (initial == null) {
            return null;
        }
        return initial.scales().stream().filter(earlier -> earlier.scale() == scale.scale())
                .map(ScaleData::score).findFirst().orElse(null);
    }

    PlanResponse toResponse(Treatment treatment, PlanData plan) {
        if (plan == null) {
            return new PlanResponse(diagnosisCode(treatment), diagnosisDescription(treatment), severity(treatment),
                    treatment.getPlannedSessions(), null, List.of(), null, List.of(), null,
                    treatment.getStatus().name());
        }
        return new PlanResponse(diagnosisCode(treatment), diagnosisDescription(treatment), severity(treatment),
                treatment.getPlannedSessions(), plan.frequencyPerWeek(),
                plan.icfItems().stream().map(IcfItem::code).toList(), plan.icfNote(),
                plan.interventions().stream().map(Enum::name).toList(), plan.reassessmentEvery(),
                treatment.getStatus().name());
    }

    /** MEJ-13: what a treatment IN_ASSESSMENT still needs to start, in the order of the assessment. */
    static List<String> missingToStart(Treatment treatment, boolean planRecorded) {
        if (!treatment.isInAssessment()) {
            return List.of();
        }
        List<String> missing = new java.util.ArrayList<>();
        if (treatment.getDiagnosis() == null) {
            missing.add("DIAGNOSIS");
        }
        if (treatment.getSeverity() == null) {
            missing.add("SEVERITY");
        }
        if (!planRecorded || treatment.getPlannedSessions() == null) {
            missing.add("PLAN");
        }
        if (treatment.getInitialPainScore() == null) {
            missing.add("PAIN_MAP");
        }
        return missing;
    }

    static String diagnosisCode(Treatment treatment) {
        return treatment.getDiagnosis() == null ? null : treatment.getDiagnosis().getCode();
    }

    static String diagnosisDescription(Treatment treatment) {
        return treatment.getDiagnosis() == null ? null : treatment.getDiagnosis().getDescription();
    }

    static String severity(Treatment treatment) {
        return treatment.getSeverity() == null ? null : treatment.getSeverity().name();
    }

    static Integer painScore(Treatment treatment) {
        return treatment.getInitialPainScore() == null ? null : (int) treatment.getInitialPainScore();
    }

    static GoalResponse toResponse(TreatmentGoal goal) {
        return new GoalResponse(goal.getId(), goal.getTerm().name(), name(goal.getTemplate()), goal.getDescription(),
                goal.getMetric().name(), goal.getMetricReference(), goal.getTargetValue(), goal.getTargetWeeks(),
                goal.getStatus().name(), goal.getAchievedOn());
    }

    static ProcedureConsentResponse toResponse(ProcedureConsent consent, String recordedByName) {
        return new ProcedureConsentResponse(consent.getId(), consent.getIntervention().name(),
                consent.getConsentedOn(), recordedByName);
    }

    private AnamnesisResponse toResponse(String chiefComplaint, AnamnesisData data) {
        if (data == null) {
            return new AnamnesisResponse(chiefComplaint, null, null, null, null, null, null, List.of(), null);
        }
        return new AnamnesisResponse(chiefComplaint, data.onsetValue(), name(data.onsetUnit()),
                name(data.mechanism()), data.mechanismOther(), name(data.course()), name(data.irritability()),
                data.factors().stream().map(f -> new FactorResponse(f.factor().name(), f.factor().group().name(),
                        f.otherText())).toList(),
                data.expectations());
    }

    private static RomResponse toResponse(RomData rom) {
        return new RomResponse(rom.movement().name(), rom.side().name(), rom.activeDegrees(), rom.passiveDegrees(),
                rom.movement().normalDegrees(), evaluation(RomEvaluation.of(rom.movement(), rom.activeDegrees())),
                evaluation(RomEvaluation.of(rom.movement(), rom.passiveDegrees())));
    }

    private static RomEvaluationResponse evaluation(RomEvaluation evaluation) {
        return evaluation.grade() == null ? null : new RomEvaluationResponse(evaluation.percent(),
                evaluation.grade().name(), evaluation.grade().label(), evaluation.grade().tone(), evaluation.label());
    }

    /**
     * A scale without bands shows its change from the earlier (initial) score, if any, and its minimal important
     * change; the initial assessment has no earlier score.
     */
    private ScaleResponse toResponse(ScaleData scale, BigDecimal earlierScore) {
        ScaleReading reading = ScaleReading.of(scale.scale(), scale.score(), earlierScore,
                minimalImportantChange(scale.scale()));
        return new ScaleResponse(scale.scale().name(), scale.scoredOn(), scale.score(),
                reading.band() == null ? null : new BandResponse(reading.band().label(), reading.band().tone()),
                reading.change(), reading.minimalImportantChange(), reading.improvement(), reading.meaningful());
    }

    BigDecimal minimalImportantChange(FunctionalScale scale) {
        return switch (scale) {
            case QUICK_DASH -> properties.assessments().quickDashMinimalImportantChange();
            case LEFS -> properties.assessments().lefsMinimalImportantChange();
            default -> null;
        };
    }

    /** The free text of the forms before MEJ-08 that has a value, read-only ("Notas del registro anterior"). */
    private static List<LegacyNoteResponse> legacyNotes(ClinicalRecord record, Treatment treatment) {
        List<LegacyNoteResponse> notes = new ArrayList<>();
        add(notes, "Hábitos", record.getHabits());
        add(notes, "Actividad física", record.getPhysicalActivity());
        add(notes, "Alergias", record.getAllergies());
        add(notes, "Medicación actual", record.getCurrentMedication());
        add(notes, "Antecedentes personales", record.getPersonalHistory());
        add(notes, "Antecedentes quirúrgicos", record.getSurgicalHistory());
        add(notes, "Antecedentes familiares", record.getFamilyHistory());
        add(notes, "Enfermedad actual", treatment.getCurrentIllness());
        add(notes, "Exámenes complementarios", treatment.getComplementaryTests());
        add(notes, "Tipo de dolor", treatment.getPainType());
        add(notes, "Zona del dolor", treatment.getPainLocation());
        add(notes, "Frecuencia del dolor", treatment.getPainFrequency());
        add(notes, "Frecuencia de las sesiones", treatment.getSessionFrequency());
        add(notes, "Objetivo", treatment.getGoal());
        return notes;
    }

    private static void add(List<LegacyNoteResponse> notes, String label, String value) {
        if (value != null && !value.isBlank()) {
            notes.add(new LegacyNoteResponse(label, value));
        }
    }

    private static Labeled labeled(CatalogOption option) {
        return new Labeled(option.name(), option.label());
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

}
