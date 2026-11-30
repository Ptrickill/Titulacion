package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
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

/** A red or yellow flag answered Yes or No (MEJ-08); a flag without a row has not been evaluated. */
@Entity
@Table(name = "treatment_anamnesis_flags")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnamnesisFlag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "anamnesis_id", nullable = false)
    private TreatmentAnamnesis anamnesis;

    @Enumerated(EnumType.STRING)
    @Column(name = "flag_code", nullable = false, length = 40)
    private ClinicalFlag flag;

    @Column(nullable = false)
    private boolean positive;

    AnamnesisFlag(TreatmentAnamnesis anamnesis, FlagAnswer answer) {
        this.anamnesis = anamnesis;
        this.flag = answer.flag();
        this.positive = answer.positive();
    }

    FlagAnswer answer() {
        return new FlagAnswer(flag, positive);
    }

}
