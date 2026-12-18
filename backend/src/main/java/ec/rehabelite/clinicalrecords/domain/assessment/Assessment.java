package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.PainZone;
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
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.envers.Audited;

/**
 * An assessment of a treatment (MEJ-08): the physical examination (posture and palpation, goniometry, Daniels scale,
 * special tests), the functional scales and, since MEJ-09, the pain map. A treatment has at most one INITIAL
 * assessment ({@code uq_assessments_initial}); since MEJ-10, any number of REASSESSMENTs, each keeping the completed
 * sessions of the treatment when it was made. Every version is kept by Envers.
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

    /**
     * MEJ-10: the completed sessions of the treatment when the assessment was made, the start of the count of the next
     * reassessment; null for an assessment saved before MEJ-10 (counts as 0).
     */
    @Column(name = "completed_sessions_at", updatable = false)
    private Integer completedSessionsAt;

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

    /** MEJ-09: whether the pain map was recorded; recorded without zones means that nothing hurts. */
    @Column(name = "pain_map_recorded", nullable = false)
    private boolean painMapRecorded;

    /** Loaded for up to 50 assessments at once (the clinical export reads every treatment of the record). */
    @OneToMany(mappedBy = "assessment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @BatchSize(size = 50)
    private List<AssessmentPainZone> painZones = new ArrayList<>();

    /**
     * An assessment started from its pain map (MEJ-09), before the examination: dated on the given day, with the
     * examination still empty.
     */
    public static Assessment startWithPainMap(Long treatmentId, AssessmentKind kind, LocalDate day,
            List<PainZone> zones, int completedSessions, Long userId, Instant now) {
        Assessment assessment = create(treatmentId, kind,
                new ExaminationData(day, null, null, null, null, null, null, null), completedSessions, userId, now);
        assessment.applyPainMap(zones);
        return assessment;
    }

    /**
     * Replaces the pain map (MEJ-09); the examination stays. The same zones change nothing.
     *
     * @return whether something changed
     */
    public boolean updatePainMap(List<PainZone> zones, Long userId, Instant now) {
        List<PainZone> normalized = PainZone.normalize(zones);
        if (painMapRecorded && normalized.equals(painMapZones())) {
            return false;
        }
        applyPainMap(normalized);
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    /** The recorded pain map, or empty when it was not recorded. */
    public Optional<List<PainZone>> painMap() {
        return painMapRecorded ? Optional.of(painMapZones()) : Optional.empty();
    }

    private List<PainZone> painMapZones() {
        return painZones.stream().map(AssessmentPainZone::zone).toList();
    }

    private void applyPainMap(List<PainZone> zones) {
        painMapRecorded = true;
        painZones.clear();
        PainZone.normalize(zones).forEach(zone -> painZones.add(new AssessmentPainZone(this, zone)));
    }

    /**
     * A new assessment of the kind.
     *
     * @param completedSessions the completed sessions of the treatment now (MEJ-10)
     */
    public static Assessment create(Long treatmentId, AssessmentKind kind, ExaminationData data,
            int completedSessions, Long userId, Instant now) {
        Assessment assessment = new Assessment();
        assessment.treatmentId = treatmentId;
        assessment.kind = kind;
        assessment.completedSessionsAt = completedSessions;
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
