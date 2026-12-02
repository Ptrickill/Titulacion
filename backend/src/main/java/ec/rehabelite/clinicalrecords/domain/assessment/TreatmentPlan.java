package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * The therapy plan of a treatment (MEJ-08): sessions per week, the ICF diagnosis and the planned interventions. One per
 * treatment, referenced by id. The estimated number of sessions is {@code treatments.planned_sessions}. Every version
 * is kept by Envers.
 */
@Entity
@Table(name = "treatment_plans")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TreatmentPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Column(name = "frequency_per_week")
    private Integer frequencyPerWeek;

    @Convert(converter = EncryptedText.class)
    @Column(name = "icf_note")
    private String icfNote;

    /** MEJ-10: every how many completed sessions to reassess; null uses the application default. */
    @Column(name = "reassessment_every")
    private Integer reassessmentEvery;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<PlanIcfItem> icfItems = new ArrayList<>();

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<PlanIntervention> interventions = new ArrayList<>();

    public static TreatmentPlan create(Long treatmentId, PlanData data, Long userId, Instant now) {
        TreatmentPlan plan = new TreatmentPlan();
        plan.treatmentId = treatmentId;
        plan.apply(data);
        plan.createdBy = userId;
        plan.createdAt = now;
        return plan;
    }

    /** @return whether something changed; the same data changes nothing */
    public boolean update(PlanData data, Long userId, Instant now) {
        if (data.equals(data())) {
            return false;
        }
        apply(data);
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    public PlanData data() {
        return new PlanData(frequencyPerWeek, icfItems.stream().map(PlanIcfItem::getItem).toList(), icfNote,
                interventions.stream().map(PlanIntervention::getIntervention).toList(), reassessmentEvery);
    }

    public List<Intervention> plannedInterventions() {
        return data().interventions();
    }

    private void apply(PlanData data) {
        frequencyPerWeek = data.frequencyPerWeek();
        icfNote = data.icfNote();
        reassessmentEvery = data.reassessmentEvery();
        icfItems.clear();
        for (IcfItem item : data.icfItems()) {
            icfItems.add(new PlanIcfItem(this, item));
        }
        interventions.clear();
        for (Intervention intervention : data.interventions()) {
            interventions.add(new PlanIntervention(this, intervention));
        }
    }

}
