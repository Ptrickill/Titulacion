package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/** An intervention planned for the treatment (MEJ-08). */
@Entity
@Table(name = "treatment_plan_interventions")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlanIntervention {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private TreatmentPlan plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "intervention_code", nullable = false, length = 40)
    private Intervention intervention;

    PlanIntervention(TreatmentPlan plan, Intervention intervention) {
        this.plan = plan;
        this.intervention = intervention;
    }

}
