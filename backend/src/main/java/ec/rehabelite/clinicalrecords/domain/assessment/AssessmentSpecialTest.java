package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.SpecialTest;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.TestResult;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.SpecialTestData;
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

/** The result of a special test, by side (MEJ-08). */
@Entity
@Table(name = "assessment_special_tests")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssessmentSpecialTest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "test_code", nullable = false, length = 40)
    private SpecialTest test;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private BodySide side;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private TestResult result;

    AssessmentSpecialTest(Assessment assessment, SpecialTestData data) {
        this.assessment = assessment;
        this.test = data.test();
        this.side = data.side();
        this.result = data.result();
    }

    SpecialTestData data() {
        return new SpecialTestData(test, side, result);
    }

}
