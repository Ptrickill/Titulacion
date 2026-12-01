package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.SurgeryData;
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

/** A surgery of the patient and its year (MEJ-08). */
@Entity
@Table(name = "clinical_background_surgeries")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BackgroundSurgery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "background_id", nullable = false)
    private ClinicalBackground background;

    @Convert(converter = EncryptedText.class)
    @Column(nullable = false)
    private String description;

    @Column(name = "surgery_year")
    private Integer year;

    BackgroundSurgery(ClinicalBackground background, SurgeryData data) {
        this.background = background;
        this.description = data.description();
        this.year = data.year();
    }

    SurgeryData data() {
        return new SurgeryData(description, year);
    }

}
