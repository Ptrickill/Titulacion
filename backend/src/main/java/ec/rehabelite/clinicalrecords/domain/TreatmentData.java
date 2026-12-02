package ec.rehabelite.clinicalrecords.domain;

/**
 * What a new treatment needs (MEJ-13): the chief complaint and, optionally, the referring physician. The diagnosis,
 * the severity, the initial EVA and the plan come from the structured assessment. Text is stored trimmed.
 */
public record TreatmentData(String chiefComplaint, String referringPhysician) {

    public TreatmentData {
        chiefComplaint = ClinicalHistoryData.strip(chiefComplaint);
        referringPhysician = ClinicalHistoryData.strip(referringPhysician);
        // Optional since MEJ-13: blank means none
        if (referringPhysician != null && referringPhysician.isEmpty()) {
            referringPhysician = null;
        }
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TreatmentData[...]";
    }

}
