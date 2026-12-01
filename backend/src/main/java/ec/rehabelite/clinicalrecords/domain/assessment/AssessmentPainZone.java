package ec.rehabelite.clinicalrecords.domain.assessment;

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

/** A painful zone of the pain map of an assessment (MEJ-09). */
@Entity
@Table(name = "assessment_pain_zones")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssessmentPainZone {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Embedded
    private PainZoneColumns columns;

    AssessmentPainZone(Assessment assessment, PainZone zone) {
        this.assessment = assessment;
        this.columns = PainZoneColumns.of(zone);
    }

    PainZone zone() {
        return columns.toZone();
    }

}
