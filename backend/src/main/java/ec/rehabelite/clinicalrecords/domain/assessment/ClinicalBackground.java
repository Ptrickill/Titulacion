package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.PhysicalActivityLevel;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SleepQuality;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SmokingStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.WorkDemand;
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
 * The structured medical history of a patient (MEJ-08): habits, work demand, allergies, contraindications, conditions,
 * surgeries and medication. One per clinical record, referenced by id. Every version is kept by Envers. The free text
 * of the record created before MEJ-08 stays in clinical_records as "Notas del registro anterior".
 */
@Entity
@Table(name = "clinical_backgrounds")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClinicalBackground {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "clinical_record_id", nullable = false, updatable = false)
    private Long clinicalRecordId;

    @Enumerated(EnumType.STRING)
    @Column(name = "physical_activity", length = 15)
    private PhysicalActivityLevel physicalActivity;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SmokingStatus smoking;

    @Enumerated(EnumType.STRING)
    @Column(name = "sleep_quality", length = 10)
    private SleepQuality sleepQuality;

    @Enumerated(EnumType.STRING)
    @Column(name = "work_demand", length = 10)
    private WorkDemand workDemand;

    @Column(name = "has_allergies")
    private Boolean hasAllergies;

    @Convert(converter = EncryptedText.class)
    @Column(name = "allergy_details")
    private String allergyDetails;

    private Boolean pacemaker;

    private Boolean pregnancy;

    @Column(name = "metal_implants")
    private Boolean metalImplants;

    @Column(name = "active_cancer")
    private Boolean activeCancer;

    @Column(name = "impaired_sensation")
    private Boolean impairedSensation;

    /** MEJ-18 (D48): null in the histories recorded before, "not asked". */
    private Boolean anticoagulation;

    @Column(name = "deep_vein_thrombosis")
    private Boolean deepVeinThrombosis;

    private Boolean epilepsy;

    @Convert(converter = EncryptedText.class)
    private String note;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "background", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BackgroundCondition> conditions = new ArrayList<>();

    @OneToMany(mappedBy = "background", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BackgroundSurgery> surgeries = new ArrayList<>();

    @OneToMany(mappedBy = "background", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BackgroundMedication> medications = new ArrayList<>();

    public static ClinicalBackground create(Long clinicalRecordId, BackgroundData data, Long userId, Instant now) {
        ClinicalBackground background = new ClinicalBackground();
        background.clinicalRecordId = clinicalRecordId;
        background.apply(data);
        background.createdBy = userId;
        background.createdAt = now;
        return background;
    }

    /**
     * Replaces the history. Nothing changes when the data is the same.
     *
     * @return whether something changed
     */
    public boolean update(BackgroundData data, Long userId, Instant now) {
        if (data.equals(data())) {
            return false;
        }
        apply(data);
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    public BackgroundData data() {
        return new BackgroundData(physicalActivity, smoking, sleepQuality, workDemand, hasAllergies, allergyDetails,
                pacemaker, pregnancy, metalImplants, activeCancer, impairedSensation, anticoagulation,
                deepVeinThrombosis, epilepsy, note,
                conditions.stream().map(BackgroundCondition::data).toList(),
                surgeries.stream().map(BackgroundSurgery::data).toList(),
                medications.stream().map(BackgroundMedication::data).toList());
    }

    private void apply(BackgroundData data) {
        physicalActivity = data.physicalActivity();
        smoking = data.smoking();
        sleepQuality = data.sleepQuality();
        workDemand = data.workDemand();
        hasAllergies = data.hasAllergies();
        allergyDetails = data.allergyDetails();
        pacemaker = data.pacemaker();
        pregnancy = data.pregnancy();
        metalImplants = data.metalImplants();
        activeCancer = data.activeCancer();
        impairedSensation = data.impairedSensation();
        anticoagulation = data.anticoagulation();
        deepVeinThrombosis = data.deepVeinThrombosis();
        epilepsy = data.epilepsy();
        note = data.note();
        conditions.clear();
        data.conditions().forEach(condition -> conditions.add(new BackgroundCondition(this, condition)));
        surgeries.clear();
        data.surgeries().forEach(surgery -> surgeries.add(new BackgroundSurgery(this, surgery)));
        medications.clear();
        data.medications().forEach(medication -> medications.add(new BackgroundMedication(this, medication)));
    }

}
