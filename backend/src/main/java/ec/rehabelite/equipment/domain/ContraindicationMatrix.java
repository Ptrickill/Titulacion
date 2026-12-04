package ec.rehabelite.equipment.domain;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.shared.domain.EquipmentType;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which contraindications of the patient's history (MEJ-08) affect each type of equipment (MEJ-12, D73). A proposal
 * <b>to be validated by the clinic</b> (docs/clinical/validacion-clinica.md): it only warns, it never blocks a
 * reservation; the physiotherapist confirms the warning and the confirmation is audited.
 *
 * <table>
 * <caption>Matrix</caption>
 * <tr><th>Type</th><th>Pacemaker</th><th>Pregnancy</th><th>Metal implants</th><th>Active cancer</th>
 * <th>Impaired sensation</th></tr>
 * <tr><td>Electrotherapy (TENS)</td><td>x</td><td>x</td><td></td><td>x</td><td>x</td></tr>
 * <tr><td>Ultrasound</td><td>x</td><td>x</td><td>x</td><td>x</td><td>x</td></tr>
 * <tr><td>Laser</td><td></td><td>x</td><td></td><td>x</td><td></td></tr>
 * <tr><td>Magnetotherapy</td><td>x</td><td>x</td><td>x</td><td>x</td><td></td></tr>
 * <tr><td>Thermotherapy</td><td></td><td>x</td><td></td><td>x</td><td>x</td></tr>
 * <tr><td>Cryotherapy</td><td></td><td></td><td></td><td></td><td>x</td></tr>
 * <tr><td>Traction</td><td></td><td>x</td><td>x</td><td>x</td><td></td></tr>
 * </table>
 */
public final class ContraindicationMatrix {

    private static final Map<EquipmentType, Set<Contraindication>> MATRIX = new EnumMap<>(EquipmentType.class);

    static {
        MATRIX.put(EquipmentType.ELECTROTHERAPY, EnumSet.of(Contraindication.PACEMAKER, Contraindication.PREGNANCY,
                Contraindication.ACTIVE_CANCER, Contraindication.IMPAIRED_SENSATION));
        MATRIX.put(EquipmentType.ULTRASOUND, EnumSet.allOf(Contraindication.class));
        MATRIX.put(EquipmentType.LASER, EnumSet.of(Contraindication.PREGNANCY, Contraindication.ACTIVE_CANCER));
        MATRIX.put(EquipmentType.MAGNETOTHERAPY, EnumSet.of(Contraindication.PACEMAKER, Contraindication.PREGNANCY,
                Contraindication.METAL_IMPLANTS, Contraindication.ACTIVE_CANCER));
        MATRIX.put(EquipmentType.THERMOTHERAPY, EnumSet.of(Contraindication.PREGNANCY,
                Contraindication.ACTIVE_CANCER, Contraindication.IMPAIRED_SENSATION));
        MATRIX.put(EquipmentType.CRYOTHERAPY, EnumSet.of(Contraindication.IMPAIRED_SENSATION));
        MATRIX.put(EquipmentType.TRACTION, EnumSet.of(Contraindication.PREGNANCY, Contraindication.METAL_IMPLANTS,
                Contraindication.ACTIVE_CANCER));
    }

    private ContraindicationMatrix() {
    }

    /** The contraindications that affect the type. */
    public static Set<Contraindication> affecting(EquipmentType type) {
        return EnumSet.copyOf(MATRIX.get(type));
    }

    /**
     * The patient's contraindications that affect the type, in the order of the catalog: the warning before reserving
     * a unit of that type; empty when there is nothing to warn about.
     */
    public static List<Contraindication> warnings(EquipmentType type, Collection<Contraindication> patient) {
        return MATRIX.get(type).stream().filter(patient::contains).sorted().toList();
    }

}
