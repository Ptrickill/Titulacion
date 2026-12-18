package ec.rehabelite.clinicalrecords.domain;

import ec.rehabelite.shared.crypto.EncryptedText;
import ec.rehabelite.shared.domain.BusinessRuleException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;
import org.hibernate.envers.RelationTargetAuditMode;

/**
 * A treatment of a clinical record: diagnostic information, initial pain assessment and therapy plan. Since MEJ-13 it
 * starts IN_ASSESSMENT with only its chief complaint (and the referring physician, optional) and the physiotherapist
 * who opens it as the current responsible; it becomes ACTIVE by itself once the assessment gives it the ICD-10
 * diagnosis, the severity, the estimated sessions and the initial EVA (from the pain map). HU-08 changes its status and
 * responsible, keeping both histories. Hibernate Envers keeps every version of its row in treatments_aud (HU-18).
 */
@Entity
@Table(name = "treatments")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Treatment {

    public static final int MIN_PAIN_SCORE = 0;
    public static final int MAX_PAIN_SCORE = 10;
    static final String PAIN_SCORE_OUT_OF_RANGE = "La EVA inicial debe estar entre 0 y 10.";
    static final String PLANNED_SESSIONS_NOT_POSITIVE = "Las sesiones planificadas deben ser mayores a 0.";
    public static final String CHIEF_COMPLAINT_REQUIRED = "Escriba el motivo de consulta.";
    public static final String STATUS_TRANSITION_NOT_ALLOWED = "Transición de estado no permitida.";
    public static final String STATUS_CHANGE_REASON_REQUIRED = "El motivo del cambio de estado es obligatorio.";
    public static final String RESPONSIBLE_CHANGE_NEEDS_ACTIVE_TREATMENT =
            "Solo se puede cambiar el responsable de un tratamiento activo o en valoración.";
    /** The reason of the automatic change from IN_ASSESSMENT to ACTIVE (MEJ-13). */
    public static final String ASSESSMENT_COMPLETED_REASON = "Valoración inicial completada.";

    /**
     * Status changes a user may ask for (HU-08, MEJ-13): an active treatment is completed or abandoned, a treatment in
     * assessment can only be abandoned (it becomes ACTIVE by itself), and an abandoned one is resumed: ACTIVE if its
     * assessment was completed, IN_ASSESSMENT otherwise (see {@link #allowedNextStatuses()}). COMPLETED is final: if
     * the patient comes back, a new treatment is opened.
     */
    private static final Map<TreatmentStatus, Set<TreatmentStatus>> ALLOWED_TRANSITIONS = Map.of(
            TreatmentStatus.IN_ASSESSMENT, EnumSet.of(TreatmentStatus.ABANDONED),
            TreatmentStatus.ACTIVE, EnumSet.of(TreatmentStatus.COMPLETED, TreatmentStatus.ABANDONED),
            TreatmentStatus.ABANDONED, EnumSet.of(TreatmentStatus.ACTIVE, TreatmentStatus.IN_ASSESSMENT),
            TreatmentStatus.COMPLETED, EnumSet.noneOf(TreatmentStatus.class));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The versions keep only the record id: the record itself is not versioned. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "clinical_record_id", nullable = false)
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private ClinicalRecord clinicalRecord;

    /** The versions keep only the code: the catalog is not versioned. Null until the assessment sets it (MEJ-13). */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "diagnosis_code")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private Icd10Diagnosis diagnosis;

    @Convert(converter = EncryptedText.class)
    @Column(name = "chief_complaint", nullable = false)
    private String chiefComplaint;

    @Convert(converter = EncryptedText.class)
    @Column(name = "current_illness")
    private String currentIllness;

    @Column(name = "referring_physician", length = 150)
    private String referringPhysician;

    @Convert(converter = EncryptedText.class)
    @Column(name = "complementary_tests")
    private String complementaryTests;

    /** Null until the assessment sets it (MEJ-13). */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Severity severity;

    @Column(name = "pain_type", length = 50)
    private String painType;

    @Column(name = "pain_location", length = 100)
    private String painLocation;

    /**
     * Visual analogue scale (EVA), 0 to 10; smallint column. Since MEJ-13, the highest intensity of the pain map of the
     * initial assessment (0 when nothing hurts), null until that map is recorded.
     */
    @Column(name = "initial_pain_score")
    private Short initialPainScore;

    @Column(name = "pain_frequency", length = 50)
    private String painFrequency;

    @Column(name = "session_frequency", length = 50)
    private String sessionFrequency;

    /** Free text of the plan before MEJ-08 ("Notas del registro anterior"); the SMART goals replace it. */
    @Convert(converter = EncryptedText.class)
    private String goal;

    /** Null until the plan of the assessment sets it (MEJ-13). */
    @Column(name = "planned_sessions")
    private Integer plannedSessions;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private TreatmentStatus status;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** Not versioned: responsible_assignments is already the history of responsibles. */
    @OneToMany(mappedBy = "treatment", cascade = CascadeType.PERSIST)
    @NotAudited
    private List<ResponsibleAssignment> responsibleAssignments = new ArrayList<>();

    /**
     * New treatment IN_ASSESSMENT (MEJ-13) whose current responsible is the physiotherapist who opens it: only its
     * chief complaint and, optionally, the referring physician.
     *
     * @throws BusinessRuleException if the chief complaint is blank
     */
    static Treatment open(ClinicalRecord clinicalRecord, TreatmentData data, Long physiotherapistId,
            LocalDate startDate, Instant now) {
        if (data.chiefComplaint() == null || data.chiefComplaint().isEmpty()) {
            throw new BusinessRuleException(CHIEF_COMPLAINT_REQUIRED);
        }
        Treatment treatment = new Treatment();
        treatment.clinicalRecord = clinicalRecord;
        treatment.chiefComplaint = data.chiefComplaint();
        treatment.referringPhysician = data.referringPhysician();
        treatment.status = TreatmentStatus.IN_ASSESSMENT;
        treatment.startDate = startDate;
        treatment.createdBy = physiotherapistId;
        treatment.createdAt = now;
        treatment.responsibleAssignments.add(ResponsibleAssignment.startingNow(treatment, physiotherapistId, now));
        return treatment;
    }

    public boolean isActive() {
        return status == TreatmentStatus.ACTIVE;
    }

    /** MEJ-13: the treatment is still being assessed. */
    public boolean isInAssessment() {
        return status == TreatmentStatus.IN_ASSESSMENT;
    }

    /** MEJ-13: the open treatment of the record, active or in assessment (a record has at most one). */
    public boolean isOpen() {
        return isActive() || isInAssessment();
    }

    /** MEJ-13: it has everything an ACTIVE treatment needs: diagnosis, severity, initial EVA and planned sessions. */
    public boolean isAssessed() {
        return diagnosis != null && severity != null && initialPainScore != null && plannedSessions != null;
    }

    /** The responsible physiotherapist now (the assignment without an end). */
    public Optional<ResponsibleAssignment> currentResponsible() {
        return responsibleAssignments.stream().filter(ResponsibleAssignment::isCurrent).findFirst();
    }

    /**
     * The statuses a user can move this treatment to now, in declaration order. An abandoned treatment is resumed as
     * ACTIVE only if its assessment was completed; otherwise it goes back to IN_ASSESSMENT (MEJ-13).
     */
    public List<TreatmentStatus> allowedNextStatuses() {
        return ALLOWED_TRANSITIONS.get(status).stream()
                .filter(next -> status != TreatmentStatus.ABANDONED
                        || (next == TreatmentStatus.ACTIVE) == isAssessed())
                .toList();
    }

    /**
     * Moves the treatment to a new status and returns the change to keep as history. Resuming an abandoned treatment
     * requires that no other treatment of the record is open (active or in assessment).
     *
     * @throws BusinessRuleException if the transition is not allowed, the reason is blank or another treatment of
     *         the record is open
     */
    public TreatmentStatusChange changeStatus(TreatmentStatus newStatus, String reason, Long changedBy,
            Instant now) {
        if (!allowedNextStatuses().contains(newStatus)) {
            throw new BusinessRuleException(STATUS_TRANSITION_NOT_ALLOWED);
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException(STATUS_CHANGE_REASON_REQUIRED);
        }
        if (status == TreatmentStatus.ABANDONED && clinicalRecord.hasOpenTreatment()) {
            throw new BusinessRuleException(ClinicalRecord.ACTIVE_TREATMENT_EXISTS);
        }
        TreatmentStatusChange change = TreatmentStatusChange.of(this, status, newStatus, reason.strip(), changedBy,
                now);
        status = newStatus;
        markUpdated(changedBy, now);
        return change;
    }

    /**
     * Hands the treatment over to another physiotherapist: the current assignment ends now and a new one starts.
     * Returns empty when the physiotherapist is already the current responsible (nothing changes).
     * <p>
     * The new assignment is returned but not added to {@link #responsibleAssignments}: the caller must flush the
     * ended assignment before persisting it, because the partial unique index allows a single current assignment and
     * Hibernate runs inserts before updates.
     *
     * @throws BusinessRuleException if the treatment is not open (active or in assessment)
     */
    public Optional<ResponsibleAssignment> reassignResponsible(Long physiotherapistId, Long changedBy, Instant now) {
        if (!isOpen()) {
            throw new BusinessRuleException(RESPONSIBLE_CHANGE_NEEDS_ACTIVE_TREATMENT);
        }
        Optional<ResponsibleAssignment> current = currentResponsible();
        if (current.isPresent() && current.get().getPhysiotherapistId().equals(physiotherapistId)) {
            return Optional.empty();
        }
        current.ifPresent(assignment -> assignment.end(now));
        markUpdated(changedBy, now);
        return Optional.of(ResponsibleAssignment.startingNow(this, physiotherapistId, now));
    }

    /**
     * The chief complaint, from the anamnesis (MEJ-08).
     *
     * @return whether it changed
     * @throws BusinessRuleException if it is blank
     */
    public boolean changeChiefComplaint(String newChiefComplaint, Long changedBy, Instant now) {
        String value = newChiefComplaint == null ? "" : newChiefComplaint.strip();
        if (value.isEmpty()) {
            throw new BusinessRuleException(CHIEF_COMPLAINT_REQUIRED);
        }
        if (value.equals(chiefComplaint)) {
            return false;
        }
        chiefComplaint = value;
        markUpdated(changedBy, now);
        return true;
    }

    /**
     * The estimated number of sessions, from the plan (MEJ-08).
     *
     * @return whether it changed
     * @throws BusinessRuleException if it is not positive
     */
    public boolean changePlannedSessions(int sessions, Long changedBy, Instant now) {
        if (sessions <= 0) {
            throw new BusinessRuleException(PLANNED_SESSIONS_NOT_POSITIVE);
        }
        if (plannedSessions != null && sessions == plannedSessions) {
            return false;
        }
        plannedSessions = sessions;
        markUpdated(changedBy, now);
        return true;
    }

    /**
     * The ICD-10 diagnosis and the severity, from "Diagnóstico y plan" (MEJ-13).
     *
     * @return whether either changed
     */
    public boolean changeDiagnosis(Icd10Diagnosis newDiagnosis, Severity newSeverity, Long changedBy, Instant now) {
        boolean sameDiagnosis = diagnosis != null && diagnosis.getCode().equals(newDiagnosis.getCode());
        if (sameDiagnosis && newSeverity == severity) {
            return false;
        }
        diagnosis = newDiagnosis;
        severity = newSeverity;
        markUpdated(changedBy, now);
        return true;
    }

    /**
     * The initial EVA, from the pain map of the initial assessment (MEJ-13): its highest intensity, 0 when nothing
     * hurts.
     *
     * @return whether it changed
     * @throws BusinessRuleException if it is outside 0–10
     */
    public boolean changeInitialPainScore(int painScore, Long changedBy, Instant now) {
        if (painScore < MIN_PAIN_SCORE || painScore > MAX_PAIN_SCORE) {
            throw new BusinessRuleException(PAIN_SCORE_OUT_OF_RANGE);
        }
        if (initialPainScore != null && initialPainScore == painScore) {
            return false;
        }
        initialPainScore = (short) painScore;
        markUpdated(changedBy, now);
        return true;
    }

    /**
     * Ends the assessment (MEJ-13, D85): a treatment IN_ASSESSMENT with its diagnosis, severity, initial EVA and planned
     * sessions becomes ACTIVE, and the change is returned to keep as history. Otherwise nothing changes.
     */
    public Optional<TreatmentStatusChange> completeAssessmentIfReady(Long changedBy, Instant now) {
        if (!isInAssessment() || !isAssessed()) {
            return Optional.empty();
        }
        TreatmentStatusChange change = TreatmentStatusChange.of(this, status, TreatmentStatus.ACTIVE,
                ASSESSMENT_COMPLETED_REASON, changedBy, now);
        status = TreatmentStatus.ACTIVE;
        markUpdated(changedBy, now);
        return Optional.of(change);
    }

    private void markUpdated(Long updatedBy, Instant now) {
        this.updatedBy = updatedBy;
        this.updatedAt = now;
    }

}
