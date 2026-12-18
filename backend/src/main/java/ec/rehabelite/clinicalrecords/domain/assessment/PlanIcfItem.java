package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import jakarta.persistence.Convert;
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

/** An ICF category of the physiotherapy diagnosis (MEJ-08), stored by its code. */
@Entity
@Table(name = "treatment_plan_icf_items")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlanIcfItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private TreatmentPlan plan;

    @Convert(converter = IcfItemConverter.class)
    @Column(name = "icf_code", nullable = false, length = 10)
    private IcfItem item;

    PlanIcfItem(TreatmentPlan plan, IcfItem item) {
        this.plan = plan;
        this.item = item;
    }

}
