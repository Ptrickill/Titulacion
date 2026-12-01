package ec.rehabelite.clinicalrecords;

/**
 * A contraindication recorded in the patient's medical history (MEJ-08), as Yes/No. The header of the assessment shows
 * the ones answered Yes, and MEJ-12 warns about them when an equipment of a type they affect is booked.
 */
public enum Contraindication {

    PACEMAKER("Marcapasos"),
    PREGNANCY("Embarazo"),
    METAL_IMPLANTS("Implantes metálicos"),
    ACTIVE_CANCER("Cáncer activo"),
    IMPAIRED_SENSATION("Alteración de la sensibilidad");

    private final String label;

    Contraindication(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
