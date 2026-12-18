package ec.rehabelite.clinicalrecords.domain.exam;

/** Values of exams.exam_type (MEJ-11), with their Spanish label. DICOM studies are out of scope. */
public enum ExamType {
    XRAY("Radiografía"),
    MRI("Resonancia magnética"),
    CT("Tomografía"),
    ULTRASOUND("Ecografía"),
    EMG("Electromiografía"),
    LABORATORY("Laboratorio"),
    MEDICAL_REPORT("Informe médico"),
    OTHER("Otro");

    private final String label;

    ExamType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
