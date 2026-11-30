package ec.rehabelite.shared.domain;

/**
 * Type of a piece of equipment of the clinic (MEJ-08, MEJ-12). The catalog of interventions (clinicalrecords) says
 * which type an intervention needs, and the equipment module (MEJ-12) classifies its units with it.
 */
public enum EquipmentType {

    ELECTROTHERAPY("Electroterapia (TENS)"),
    ULTRASOUND("Ultrasonido"),
    LASER("Láser"),
    MAGNETOTHERAPY("Magnetoterapia"),
    THERMOTHERAPY("Termoterapia"),
    CRYOTHERAPY("Crioterapia"),
    TRACTION("Tracción");

    private final String label;

    EquipmentType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
