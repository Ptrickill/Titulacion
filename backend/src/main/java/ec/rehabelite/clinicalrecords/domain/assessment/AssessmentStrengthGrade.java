package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.MuscleGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.StrengthData;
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

/** A grade of the Daniels scale of a muscle group, by side (MEJ-08). */
@Entity
@Table(name = "assessment_strength_grades")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssessmentStrengthGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false)
    private Assessment assessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "muscle_group_code", nullable = false, length = 40)
    private MuscleGroup muscleGroup;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private BodySide side;

    @Column(nullable = false)
    private int grade;

    AssessmentStrengthGrade(Assessment assessment, StrengthData data) {
        this.assessment = assessment;
        this.muscleGroup = data.muscleGroup();
        this.side = data.side();
        this.grade = data.grade();
    }

    StrengthData data() {
        return new StrengthData(muscleGroup, side, grade);
    }

}
