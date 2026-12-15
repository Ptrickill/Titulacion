package ec.rehabelite.clinicalrecords.domain.assessment;

import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.clean;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.listOf;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.require;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.requireUnique;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.ConditionKind;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.MedicalCondition;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.PhysicalActivityLevel;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SleepQuality;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.SmokingStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.WorkDemand;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The medical history of the patient (MEJ-08, tab "Antecedentes"), normalized: trimmed texts, blank as null, the
 * details of the allergies only when the patient has allergies and the text of "Otra" only for that option. The
 * contraindications are Yes/No; null means not recorded yet.
 */
public record BackgroundData(
        PhysicalActivityLevel physicalActivity,
        SmokingStatus smoking,
        SleepQuality sleepQuality,
        WorkDemand workDemand,
        Boolean hasAllergies,
        String allergyDetails,
        Boolean pacemaker,
        Boolean pregnancy,
        Boolean metalImplants,
        Boolean activeCancer,
        Boolean impairedSensation,
        Boolean anticoagulation,
        Boolean deepVeinThrombosis,
        Boolean epilepsy,
        String note,
        List<ConditionData> conditions,
        List<SurgeryData> surgeries,
        List<MedicationData> medications) {

    static final String OTHER_CONDITION_TEXT = "Escriba cuál es la otra condición.";
    static final String REPEATED_CONDITION = "Una condición se repite en los antecedentes.";

    public BackgroundData {
        allergyDetails = Boolean.TRUE.equals(hasAllergies) ? clean(allergyDetails) : null;
        note = clean(note);
        conditions = listOf(conditions);
        surgeries = listOf(surgeries);
        medications = listOf(medications);
        requireUnique(conditions, c -> c.kind() + ":" + c.condition(), REPEATED_CONDITION);
    }

    /** A condition of the personal or the family history. */
    public record ConditionData(ConditionKind kind, MedicalCondition condition, String otherText) {

        public ConditionData {
            otherText = condition == MedicalCondition.OTHER ? clean(otherText) : null;
            require(condition != MedicalCondition.OTHER || otherText != null, OTHER_CONDITION_TEXT);
        }

        @Override
        public String toString() {
            return "ConditionData[" + kind + ", " + condition + "]";
        }
    }

    /** A surgery and its year (optional). */
    public record SurgeryData(String description, Integer year) {

        public SurgeryData {
            description = clean(description);
            require(description != null, "Escriba la cirugía.");
        }

        @Override
        public String toString() {
            return "SurgeryData[...]";
        }
    }

    /** A medication and its dose (optional). */
    public record MedicationData(String name, String dosage) {

        public MedicationData {
            name = clean(name);
            dosage = clean(dosage);
            require(name != null, "Escriba el medicamento.");
        }

        @Override
        public String toString() {
            return "MedicationData[...]";
        }
    }

    /** The contraindications answered Yes. */
    public Set<Contraindication> contraindications() {
        Set<Contraindication> yes = EnumSet.noneOf(Contraindication.class);
        if (Boolean.TRUE.equals(pacemaker)) {
            yes.add(Contraindication.PACEMAKER);
        }
        if (Boolean.TRUE.equals(pregnancy)) {
            yes.add(Contraindication.PREGNANCY);
        }
        if (Boolean.TRUE.equals(metalImplants)) {
            yes.add(Contraindication.METAL_IMPLANTS);
        }
        if (Boolean.TRUE.equals(activeCancer)) {
            yes.add(Contraindication.ACTIVE_CANCER);
        }
        if (Boolean.TRUE.equals(impairedSensation)) {
            yes.add(Contraindication.IMPAIRED_SENSATION);
        }
        if (Boolean.TRUE.equals(anticoagulation)) {
            yes.add(Contraindication.ANTICOAGULATION);
        }
        if (Boolean.TRUE.equals(deepVeinThrombosis)) {
            yes.add(Contraindication.DEEP_VEIN_THROMBOSIS);
        }
        if (Boolean.TRUE.equals(epilepsy)) {
            yes.add(Contraindication.EPILEPSY);
        }
        return yes;
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "BackgroundData[...]";
    }

}
