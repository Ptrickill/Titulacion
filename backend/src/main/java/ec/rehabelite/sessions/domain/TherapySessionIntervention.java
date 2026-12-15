package ec.rehabelite.sessions.domain;

import ec.rehabelite.sessions.domain.SoapDetails.AppliedIntervention;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * An intervention applied in a SOAP session (MEJ-10), from the catalog of the plan, with its duration and, since
 * MEJ-12, the unit of equipment used and, since MEJ-18, the material used (codes only).
 */
@Entity
@Table(name = "therapy_session_interventions")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TherapySessionIntervention {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "therapy_session_id", nullable = false)
    private TherapySession session;

    @Column(name = "intervention_code", nullable = false, length = 40)
    private String interventionCode;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    /** MEJ-12: the unit of equipment used, or null; an id of the {@code equipment} module, without a JPA relation. */
    @Column(name = "equipment_unit_id")
    private Long equipmentUnitId;

    /** MEJ-18: the codes of the material used, separated by commas in the order of the catalog, or null. */
    @Column(length = 80)
    private String materials;

    TherapySessionIntervention(TherapySession session, AppliedIntervention intervention) {
        this.session = session;
        this.interventionCode = intervention.code();
        this.durationMinutes = intervention.durationMinutes();
        this.equipmentUnitId = intervention.equipmentUnitId();
        this.materials = intervention.materials().isEmpty() ? null : String.join(",", intervention.materials());
    }

    AppliedIntervention data() {
        return new AppliedIntervention(interventionCode, durationMinutes, equipmentUnitId,
                materials == null ? List.of() : List.of(materials.split(",")));
    }

}
