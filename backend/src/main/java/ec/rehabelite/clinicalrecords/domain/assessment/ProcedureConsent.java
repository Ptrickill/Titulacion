package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import ec.rehabelite.shared.domain.InvalidRequestException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * The clinical consent of the patient to an invasive procedure of the treatment (MEJ-08: dry needling), signed on
 * paper; the system keeps the day and who recorded it. It is not a LOPDP consent. Never changed nor deleted.
 */
@Entity
@Table(name = "procedure_consents")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProcedureConsent {

    static final String NOT_INVASIVE = "Solo las intervenciones invasivas necesitan el consentimiento del procedimiento.";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "intervention_code", nullable = false, length = 40, updatable = false)
    private Intervention intervention;

    @Column(name = "consented_on", nullable = false, updatable = false)
    private LocalDate consentedOn;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private Long recordedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** @throws InvalidRequestException if the intervention is not invasive */
    public static ProcedureConsent record(Long treatmentId, Intervention intervention, LocalDate consentedOn,
            Long recordedBy, Instant now) {
        if (!intervention.invasive()) {
            throw new InvalidRequestException(NOT_INVASIVE);
        }
        ProcedureConsent consent = new ProcedureConsent();
        consent.treatmentId = treatmentId;
        consent.intervention = intervention;
        consent.consentedOn = consentedOn;
        consent.recordedBy = recordedBy;
        consent.createdAt = now;
        return consent;
    }

}
