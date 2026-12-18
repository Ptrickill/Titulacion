package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import java.math.BigDecimal;
import java.time.LocalDate;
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

/** The score of a functional scale on a day (MEJ-08). */
@Entity
@Table(name = "assessment_scale_scores")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssessmentScaleScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "scale_code", nullable = false, length = 20)
    private FunctionalScale scale;

    @Column(name = "scored_on", nullable = false)
    private LocalDate scoredOn;

    @Column(nullable = false, precision = 5, scale = 1)
    private BigDecimal score;

    AssessmentScaleScore(Assessment assessment, ScaleData data) {
        this.assessment = assessment;
        this.scale = data.scale();
        this.scoredOn = data.scoredOn();
        this.score = data.score();
    }

    ScaleData data() {
        return new ScaleData(scale, scoredOn, score);
    }

}
