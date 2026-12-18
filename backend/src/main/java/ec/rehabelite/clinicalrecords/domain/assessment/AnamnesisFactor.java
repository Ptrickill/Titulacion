package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.PainFactor;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FactorData;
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

/** A chip of the pain behaviour: what aggravates or relieves it, or its 24-hour pattern (MEJ-08). */
@Entity
@Table(name = "treatment_anamnesis_factors")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnamnesisFactor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "anamnesis_id", nullable = false)
    private TreatmentAnamnesis anamnesis;

    @Enumerated(EnumType.STRING)
    @Column(name = "factor_code", nullable = false, length = 40)
    private PainFactor factor;

    @Convert(converter = EncryptedText.class)
    @Column(name = "other_text")
    private String otherText;

    AnamnesisFactor(TreatmentAnamnesis anamnesis, FactorData data) {
        this.anamnesis = anamnesis;
        this.factor = data.factor();
        this.otherText = data.otherText();
    }

    FactorData data() {
        return new FactorData(factor, otherText);
    }

}
