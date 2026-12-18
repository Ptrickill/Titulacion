package ec.rehabelite.shared.domain;

/**
 * Type of a piece of equipment of the clinic (MEJ-08, MEJ-12). The catalog of interventions (clinicalrecords) says
 * which type an intervention needs, and the equipment module (MEJ-12) classifies its units with it. Since MEJ-18 (D43)
 * also the percussion device, the massager, virtual reality, the Rocher cage, the treadmill and the stationary bike. No
 * code is longer than 20 characters, the length of the column.
 */
public enum EquipmentType {

    ELECTROTHERAPY("Electroterapia (corrientes analgésicas y de estimulación)"),
    ULTRASOUND("Ultrasonido"),
    LASER("Láser"),
    MAGNETOTHERAPY("Magnetoterapia"),
    THERMOTHERAPY("Termoterapia"),
    CRYOTHERAPY("Crioterapia"),
    TRACTION("Tracción"),
    PERCUSSION("Percutor de alta intensidad"),
    MASSAGER("Masajeador"),
    VIRTUAL_REALITY("Realidad virtual"),
    ROCHER_CAGE("Jaula de Rocher"),
    TREADMILL("Caminadora"),
    STATIONARY_BIKE("Bicicleta estática");

    private final String label;

    EquipmentType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
