package ec.rehabelite.equipment;

import ec.rehabelite.shared.domain.EquipmentType;

/** A unit of equipment as other modules see it (MEJ-12): its id, name, code and type. */
public record EquipmentUnitSummary(Long id, String name, String code, EquipmentType type) {

    /** "Name (CODE)", e.g. "Ultrasonido Sonopuls (US-01)". */
    public String label() {
        return name + " (" + code + ")";
    }

}
