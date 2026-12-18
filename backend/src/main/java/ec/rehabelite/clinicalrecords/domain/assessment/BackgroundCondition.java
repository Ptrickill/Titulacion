package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.ConditionKind;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.MedicalCondition;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.ConditionData;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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

/** A condition of the personal or the family history (MEJ-08). */
@Entity
@Table(name = "clinical_background_conditions")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BackgroundCondition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "background_id", nullable = false)
    private ClinicalBackground background;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ConditionKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_code", nullable = false, length = 40)
    private MedicalCondition condition;

    @Convert(converter = EncryptedText.class)
    @Column(name = "other_text")
    private String otherText;

    BackgroundCondition(ClinicalBackground background, ConditionData data) {
        this.background = background;
        this.kind = data.kind();
        this.condition = data.condition();
        this.otherText = data.otherText();
    }

    ConditionData data() {
        return new ConditionData(kind, condition, otherText);
    }

}
