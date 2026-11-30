package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTemplate;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTerm;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * A SMART goal of a treatment (MEJ-08), in progress or achieved (with the day). MEJ-10 suggests marking it achieved
 * at a reassessment. Every version is kept by Envers.
 */
@Entity
@Table(name = "treatment_goals")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TreatmentGoal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private GoalTerm term;

    @Enumerated(EnumType.STRING)
    @Column(name = "template_code", length = 40)
    private GoalTemplate template;

    @Convert(converter = EncryptedText.class)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private GoalMetric metric;

    @Column(name = "metric_reference", length = 40)
    private String metricReference;

    @Column(name = "target_value", precision = 6, scale = 1)
    private BigDecimal targetValue;

    @Column(name = "target_weeks", nullable = false)
    private int targetWeeks;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private GoalStatus status;

    @Column(name = "achieved_on")
    private LocalDate achievedOn;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public static TreatmentGoal create(Long treatmentId, GoalData data, Long userId, Instant now) {
        TreatmentGoal goal = new TreatmentGoal();
        goal.treatmentId = treatmentId;
        goal.apply(data);
        goal.status = GoalStatus.IN_PROGRESS;
        goal.createdBy = userId;
        goal.createdAt = now;
        return goal;
    }

    /**
     * Replaces the goal and sets its status: achieved on {@code today} when it becomes achieved, in progress again
     * without a day.
     *
     * @return whether something changed; the same data and status change nothing
     */
    public boolean update(GoalData data, GoalStatus newStatus, LocalDate today, Long userId, Instant now) {
        if (data.equals(data()) && newStatus == status) {
            return false;
        }
        apply(data);
        if (newStatus != status) {
            status = newStatus;
            achievedOn = newStatus == GoalStatus.ACHIEVED ? today : null;
        }
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    public GoalData data() {
        return new GoalData(term, template, description, metric, metricReference, targetValue, targetWeeks);
    }

    private void apply(GoalData data) {
        term = data.term();
        template = data.template();
        description = data.description();
        metric = data.metric();
        metricReference = data.metricReference();
        targetValue = data.targetValue();
        targetWeeks = data.targetWeeks();
    }

}
