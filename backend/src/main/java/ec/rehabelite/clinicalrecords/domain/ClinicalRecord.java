package ec.rehabelite.clinicalrecords.domain;

import ec.rehabelite.shared.crypto.EncryptedText;
import ec.rehabelite.shared.domain.BusinessRuleException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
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

/**
 * The clinical record of a patient (one per patient): habits and medical history, plus its treatments. The
 * patient is referenced by id only; the patients module owns the personal data. Since MEJ-08 the structured history
 * lives in clinical_backgrounds; the free text here is kept, optional, as "Notas del registro anterior".
 */
@Entity
@Table(name = "clinical_records")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClinicalRecord {

    public static final String ACTIVE_TREATMENT_EXISTS = "El paciente ya tiene un tratamiento activo o en valoración.";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Convert(converter = EncryptedText.class)
    private String habits;

    @Convert(converter = EncryptedText.class)
    @Column(name = "physical_activity")
    private String physicalActivity;

    @Convert(converter = EncryptedText.class)
    private String allergies;

    @Convert(converter = EncryptedText.class)
    @Column(name = "current_medication")
    private String currentMedication;

    @Convert(converter = EncryptedText.class)
    @Column(name = "personal_history")
    private String personalHistory;

    @Convert(converter = EncryptedText.class)
    @Column(name = "surgical_history")
    private String surgicalHistory;

    @Convert(converter = EncryptedText.class)
    @Column(name = "family_history")
    private String familyHistory;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "clinicalRecord", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    private List<Treatment> treatments = new ArrayList<>();

    public static ClinicalRecord create(Long patientId, ClinicalHistoryData history, Long createdBy, Instant now) {
        ClinicalRecord record = new ClinicalRecord();
        record.patientId = patientId;
        record.apply(history);
        record.createdBy = createdBy;
        record.createdAt = now;
        return record;
    }

    /**
     * Replaces the habits and medical history (HU-09); the treatments are not touched. Nothing changes when the data
     * is the same.
     *
     * @return whether something changed (and updatedBy/updatedAt were set)
     */
    public boolean update(ClinicalHistoryData history, Long updatedBy, Instant now) {
        if (history.equals(historyData())) {
            return false;
        }
        apply(history);
        this.updatedBy = updatedBy;
        this.updatedAt = now;
        return true;
    }

    public ClinicalHistoryData historyData() {
        return new ClinicalHistoryData(habits, physicalActivity, allergies, currentMedication, personalHistory,
                surgicalHistory, familyHistory);
    }

    private void apply(ClinicalHistoryData history) {
        habits = history.habits();
        physicalActivity = history.physicalActivity();
        allergies = history.allergies();
        currentMedication = history.currentMedication();
        personalHistory = history.personalHistory();
        surgicalHistory = history.surgicalHistory();
        familyHistory = history.familyHistory();
    }

    /**
     * Opens a new treatment IN_ASSESSMENT (MEJ-13) with the given physiotherapist as current responsible. A record has
     * at most one open treatment (active or in assessment); HU-08 closes them (completed or abandoned).
     *
     * @throws BusinessRuleException if a treatment is still open, or the chief complaint is blank
     */
    public Treatment openTreatment(TreatmentData data, Long physiotherapistId, LocalDate startDate, Instant now) {
        if (hasOpenTreatment()) {
            throw new BusinessRuleException(ACTIVE_TREATMENT_EXISTS);
        }
        Treatment treatment = Treatment.open(this, data, physiotherapistId, startDate, now);
        treatments.add(treatment);
        return treatment;
    }

    /** MEJ-13: a treatment of the record is active or in assessment. */
    public boolean hasOpenTreatment() {
        return treatments.stream().anyMatch(Treatment::isOpen);
    }

}
