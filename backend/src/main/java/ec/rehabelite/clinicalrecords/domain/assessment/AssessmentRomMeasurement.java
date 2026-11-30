package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/** Active and passive range of a movement, in degrees, by side (MEJ-08). */
@Entity
@Table(name = "assessment_rom_measurements")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssessmentRomMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_code", nullable = false, length = 40)
    private RomMovement movement;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private BodySide side;

    @Column(name = "active_degrees")
    private Integer activeDegrees;

    @Column(name = "passive_degrees")
    private Integer passiveDegrees;

    AssessmentRomMeasurement(Assessment assessment, RomData data) {
        this.assessment = assessment;
        this.movement = data.movement();
        this.side = data.side();
        this.activeDegrees = data.activeDegrees();
        this.passiveDegrees = data.passiveDegrees();
    }

    RomData data() {
        return new RomData(movement, side, activeDegrees, passiveDegrees);
    }

}
