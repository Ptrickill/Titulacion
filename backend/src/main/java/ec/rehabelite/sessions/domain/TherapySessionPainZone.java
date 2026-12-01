package ec.rehabelite.sessions.domain;

import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.PainZoneColumns;
import jakarta.persistence.Embedded;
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

/** A painful zone of the pain map of a therapy session (MEJ-09), with the same columns as the assessment's. */
@Entity
@Table(name = "therapy_session_pain_zones")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TherapySessionPainZone {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "therapy_session_id", nullable = false)
    private TherapySession session;

    @Embedded
    private PainZoneColumns columns;

    TherapySessionPainZone(TherapySession session, PainZone zone) {
        this.session = session;
        this.columns = PainZoneColumns.of(zone);
    }

    PainZone zone() {
        return columns.toZone();
    }

}
