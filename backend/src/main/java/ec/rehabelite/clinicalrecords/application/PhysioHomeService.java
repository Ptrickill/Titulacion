package ec.rehabelite.clinicalrecords.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.clinicalrecords.TreatmentSessionFacts;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesis;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentAnamnesisRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlan;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentPlanRepository;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import java.text.Collator;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The day of the physiotherapist, "Inicio" (MEJ-10): among the ACTIVE treatments where the authenticated
 * physiotherapist is the current responsible, the reassessments that are due and the patients with a red flag answered
 * Yes. The appointments of the day come from "Mi agenda". Each listed treatment is audited as READ Treatment, in one
 * insert. A fixed number of statements, whatever the number of treatments: the treatments, the patient names, their
 * assessments, plans, completed sessions and anamneses with their flags, and the audit insert.
 */
@Service
@RequiredArgsConstructor
public class PhysioHomeService {

    private final TreatmentRepository treatmentRepository;
    private final AssessmentRepository assessmentRepository;
    private final TreatmentPlanRepository planRepository;
    private final TreatmentAnamnesisRepository anamnesisRepository;
    private final TreatmentSessionFacts sessionFacts;
    private final PatientDirectory patientDirectory;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final AppProperties properties;

    /** A treatment of "Inicio" with the name of its patient. */
    public record HomeTreatment(Treatment treatment, String patientName) {
    }

    /** A reassessment due (D65). */
    public record DueReassessment(HomeTreatment treatment, ReassessmentStatus status) {
    }

    /** A patient with red flags answered Yes ("Derivación médica sugerida"). */
    public record RedFlagPatient(HomeTreatment treatment, List<ClinicalFlag> flags) {
    }

    /** "Inicio": both lists ordered by the patient's last and first names. */
    public record PhysioHome(List<DueReassessment> reassessments, List<RedFlagPatient> redFlags) {
    }

    @Transactional
    public PhysioHome home() {
        Long userId = currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("Inicio needs an authenticated user"));
        // MEJ-13: the red flags also of the treatments in assessment; the reassessments only of the active ones
        List<Treatment> treatments = treatmentRepository.findOfCurrentResponsible(TreatmentStatus.OPEN, userId);
        if (treatments.isEmpty()) {
            return new PhysioHome(List.of(), List.of());
        }
        List<Long> ids = treatments.stream().map(Treatment::getId).toList();
        Map<Long, String> names = patientDirectory.fullNames(
                treatments.stream().map(t -> t.getClinicalRecord().getPatientId()).distinct().toList());
        Map<Long, Assessment> lastAssessments = assessmentRepository.findByTreatmentIdIn(ids).stream()
                .collect(toMap(Assessment::getTreatmentId, Function.identity(), PhysioHomeService::later));
        Map<Long, Integer> plans = planRepository.findByTreatmentIdIn(ids).stream()
                .filter(plan -> plan.getReassessmentEvery() != null)
                .collect(toMap(TreatmentPlan::getTreatmentId, TreatmentPlan::getReassessmentEvery));
        Map<Long, Long> completed = sessionFacts.completedCounts(ids);
        Map<Long, List<ClinicalFlag>> redFlags = anamnesisRepository.findWithFlags(ids).stream()
                .collect(toMap(TreatmentAnamnesis::getTreatmentId, TreatmentAnamnesis::positiveRedFlags));

        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-EC"));
        Comparator<HomeTreatment> byName = Comparator.comparing(HomeTreatment::patientName,
                Comparator.nullsLast(collator::compare));
        List<DueReassessment> due = treatments.stream()
                .filter(Treatment::isActive)
                .map(treatment -> {
                    Assessment last = lastAssessments.get(treatment.getId());
                    ReassessmentStatus status = ReassessmentStatus.of(true, plans.get(treatment.getId()),
                            properties.assessments().reassessmentEvery(), completed.getOrDefault(treatment.getId(), 0L),
                            last == null ? null : last.getCompletedSessionsAt(),
                            last == null ? null : last.getAssessedOn());
                    return new DueReassessment(home(treatment, names), status);
                })
                .filter(reassessment -> reassessment.status().due())
                .sorted(Comparator.comparing(DueReassessment::treatment, byName))
                .toList();
        List<RedFlagPatient> flagged = treatments.stream()
                .filter(treatment -> !redFlags.getOrDefault(treatment.getId(), List.of()).isEmpty())
                .map(treatment -> new RedFlagPatient(home(treatment, names), redFlags.get(treatment.getId())))
                .sorted(Comparator.comparing(RedFlagPatient::treatment, byName))
                .toList();

        Set<Long> listed = new LinkedHashSet<>();
        due.forEach(item -> listed.add(item.treatment().treatment().getId()));
        flagged.forEach(item -> listed.add(item.treatment().treatment().getId()));
        if (!listed.isEmpty()) {
            auditLogService.recordAll(AuditAction.READ, ClinicalRecordService.TREATMENT_ENTITY, List.copyOf(listed));
        }
        return new PhysioHome(due, flagged);
    }

    private static HomeTreatment home(Treatment treatment, Map<Long, String> names) {
        return new HomeTreatment(treatment, names.get(treatment.getClinicalRecord().getPatientId()));
    }

    /** The most recent of two assessments of a treatment (day, then id). */
    private static Assessment later(Assessment a, Assessment b) {
        int byDay = a.getAssessedOn().compareTo(b.getAssessedOn());
        if (byDay != 0) {
            return byDay > 0 ? a : b;
        }
        return a.getId() > b.getId() ? a : b;
    }

}
