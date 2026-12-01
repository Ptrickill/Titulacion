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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/** An intervention applied in a SOAP session (MEJ-10), from the catalog of the plan, with its duration. */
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

    TherapySessionIntervention(TherapySession session, AppliedIntervention intervention) {
        this.session = session;
        this.interventionCode = intervention.code();
        this.durationMinutes = intervention.durationMinutes();
    }

    AppliedIntervention data() {
        return new AppliedIntervention(interventionCode, durationMinutes);
    }

}
