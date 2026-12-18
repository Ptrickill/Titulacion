package ec.rehabelite.equipment.domain;

/** Status of a unit of equipment (MEJ-12): only an available unit can be reserved. */
public enum EquipmentUnitStatus {

    AVAILABLE("Disponible"),
    MAINTENANCE("En mantenimiento"),
    OUT_OF_SERVICE("Fuera de servicio");

    private final String label;

    EquipmentUnitStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
