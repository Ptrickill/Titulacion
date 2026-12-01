package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.MedicationData;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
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

/** A medication the patient takes and its dose (MEJ-08). */
@Entity
@Table(name = "clinical_background_medications")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BackgroundMedication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "background_id", nullable = false)
    private ClinicalBackground background;

    @Convert(converter = EncryptedText.class)
    @Column(nullable = false)
    private String name;

    @Convert(converter = EncryptedText.class)
    private String dosage;

    BackgroundMedication(ClinicalBackground background, MedicationData data) {
        this.background = background;
        this.name = data.name();
        this.dosage = data.dosage();
    }

    MedicationData data() {
        return new MedicationData(name, dosage);
    }

}
