package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Course;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Irritability;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Mechanism;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.OnsetUnit;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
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
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * The anamnesis of a treatment (MEJ-08) with its pain factors and its red and yellow flags; one per treatment,
 * referenced by id. It starts empty with the first save of either tab. Every version is kept by Envers.
 */
@Entity
@Table(name = "treatment_anamneses")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TreatmentAnamnesis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Column(name = "onset_value")
    private Integer onsetValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "onset_unit", length = 10)
    private OnsetUnit onsetUnit;

    @Enumerated(EnumType.STRING)
    @Column(length = 15)
    private Mechanism mechanism;

    @Convert(converter = EncryptedText.class)
    @Column(name = "mechanism_other")
    private String mechanismOther;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Course course;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Irritability irritability;

    @Convert(converter = EncryptedText.class)
    private String expectations;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "anamnesis", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AnamnesisFactor> factors = new ArrayList<>();

    @OneToMany(mappedBy = "anamnesis", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<AnamnesisFlag> flags = new ArrayList<>();

    /** An empty anamnesis of the treatment, filled by the first save. */
    public static TreatmentAnamnesis start(Long treatmentId, Long userId, Instant now) {
        TreatmentAnamnesis anamnesis = new TreatmentAnamnesis();
        anamnesis.treatmentId = treatmentId;
        anamnesis.createdBy = userId;
        anamnesis.createdAt = now;
        return anamnesis;
    }

    /** @return whether something changed; the same data changes nothing */
    public boolean update(AnamnesisData data, Long userId, Instant now) {
        if (data.equals(data())) {
            return false;
        }
        onsetValue = data.onsetValue();
        onsetUnit = data.onsetUnit();
        mechanism = data.mechanism();
        mechanismOther = data.mechanismOther();
        course = data.course();
        irritability = data.irritability();
        expectations = data.expectations();
        factors.clear();
        data.factors().forEach(factor -> factors.add(new AnamnesisFactor(this, factor)));
        touch(userId, now);
        return true;
    }

    /** @return whether something changed; the same answers change nothing */
    public boolean updateFlags(List<FlagAnswer> answers, Long userId, Instant now) {
        List<FlagAnswer> normalized = AnamnesisData.normalizeFlags(answers);
        if (normalized.equals(flagAnswers())) {
            return false;
        }
        flags.clear();
        normalized.forEach(answer -> flags.add(new AnamnesisFlag(this, answer)));
        touch(userId, now);
        return true;
    }

    public AnamnesisData data() {
        return new AnamnesisData(onsetValue, onsetUnit, mechanism, mechanismOther, course, irritability,
                factors.stream().map(AnamnesisFactor::data).toList(), expectations);
    }

    public List<FlagAnswer> flagAnswers() {
        return AnamnesisData.normalizeFlags(flags.stream().map(AnamnesisFlag::answer).toList());
    }

    /** The red flags answered Yes, in the order of the catalog. */
    public List<ClinicalFlag> positiveRedFlags() {
        return flagAnswers().stream().filter(FlagAnswer::positive).map(FlagAnswer::flag)
                .filter(ClinicalFlag::isRed).toList();
    }

    private void touch(Long userId, Instant now) {
        updatedBy = userId;
        updatedAt = now;
    }

}
