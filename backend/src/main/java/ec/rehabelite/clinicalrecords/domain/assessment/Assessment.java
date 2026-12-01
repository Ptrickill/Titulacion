package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * An assessment of a treatment (MEJ-08): the physical examination (posture and palpation, goniometry, Daniels scale,
 * special tests) and the functional scales. A treatment has at most one INITIAL assessment
 * ({@code uq_assessments_initial}); MEJ-10 adds the reassessments. Every version is kept by Envers.
 */
@Entity
@Table(name = "assessments")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Assessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15, updatable = false)
    private AssessmentKind kind;

    @Column(name = "assessed_on", nullable = false)
    private LocalDate assessedOn;

    @Convert(converter = EncryptedText.class)
    @Column(name = "posture_note")
    private String postureNote;

    @Convert(converter = EncryptedText.class)
    @Column(name = "palpation_note")
    private String palpationNote;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AssessmentFinding> findings = new ArrayList<>();

    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AssessmentRomMeasurement> rom = new ArrayList<>();

    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AssessmentStrengthGrade> strength = new ArrayList<>();

    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AssessmentSpecialTest> specialTests = new ArrayList<>();

    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AssessmentScaleScore> scales = new ArrayList<>();

    public static Assessment create(Long treatmentId, AssessmentKind kind, ExaminationData data, Long userId,
            Instant now) {
        Assessment assessment = new Assessment();
        assessment.treatmentId = treatmentId;
        assessment.kind = kind;
        assessment.apply(data);
        assessment.createdBy = userId;
        assessment.createdAt = now;
        return assessment;
    }

    /** @return whether something changed; the same data changes nothing */
    public boolean update(ExaminationData data, Long userId, Instant now) {
        if (data.equals(data())) {
            return false;
        }
        apply(data);
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    public ExaminationData data() {
        return new ExaminationData(assessedOn, findings.stream().map(AssessmentFinding::getFinding).toList(),
                postureNote, palpationNote, rom.stream().map(AssessmentRomMeasurement::data).toList(),
                strength.stream().map(AssessmentStrengthGrade::data).toList(),
                specialTests.stream().map(AssessmentSpecialTest::data).toList(),
                scales.stream().map(AssessmentScaleScore::data).toList());
    }

    private void apply(ExaminationData data) {
        assessedOn = data.assessedOn();
        postureNote = data.postureNote();
        palpationNote = data.palpationNote();
        findings.clear();
        data.findings().forEach(finding -> findings.add(new AssessmentFinding(this, finding)));
        rom.clear();
        data.rom().forEach(measurement -> rom.add(new AssessmentRomMeasurement(this, measurement)));
        strength.clear();
        data.strength().forEach(grade -> strength.add(new AssessmentStrengthGrade(this, grade)));
        specialTests.clear();
        data.specialTests().forEach(test -> specialTests.add(new AssessmentSpecialTest(this, test)));
        scales.clear();
        data.scales().forEach(score -> scales.add(new AssessmentScaleScore(this, score)));
    }

}
