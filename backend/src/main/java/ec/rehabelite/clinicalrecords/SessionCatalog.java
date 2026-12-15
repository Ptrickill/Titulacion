package ec.rehabelite.clinicalrecords;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.MuscleGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.HomeExercise;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Material;
import ec.rehabelite.shared.domain.EquipmentType;
import java.util.Arrays;
import java.util.Optional;

/**
 * The options of the clinical catalogs that a SOAP therapy session uses (MEJ-10): the movements of the goniometry and
 * the muscle groups of the Daniels scale (key measurements), the interventions of the plan, the material used in them
 * (MEJ-18) and the templates of the home exercises. The catalogs live in clinicalrecords; sessions stores their codes and reads them only here, never
 * through the internal enums. Codes and labels only: no patient data.
 */
public final class SessionCatalog {

    private SessionCatalog() {
    }

    /**
     * An option of a catalog.
     *
     * @param position its place in the catalog, to keep the lists in the order of the catalog
     * @param sided    whether it is measured on a side (left or right); always false for an exercise
     */
    public record Entry(String code, String label, int position, boolean sided) {
    }

    /**
     * An intervention, whether it is invasive (it needs the clinical consent of the procedure) and the type of equipment
     * it uses, or null (MEJ-12: the unit used in the session must be of that type).
     */
    public record InterventionEntry(String code, String label, int position, boolean invasive,
            EquipmentType equipmentType) {
    }

    /** A movement of the goniometry, e.g. KNEE_FLEXION, with its region in the label ("Rodilla · Flexión"). */
    public static Optional<Entry> movement(String code) {
        return Arrays.stream(RomMovement.values()).filter(m -> m.name().equals(code)).findFirst()
                .map(m -> new Entry(m.name(), m.region().label() + " · " + m.label(), m.ordinal(), m.sided()));
    }

    /** A muscle group of the Daniels scale (0 to 5). */
    public static Optional<Entry> muscleGroup(String code) {
        return Arrays.stream(MuscleGroup.values()).filter(g -> g.name().equals(code)).findFirst()
                .map(g -> new Entry(g.name(), g.label(), g.ordinal(), g.sided()));
    }

    public static Optional<InterventionEntry> intervention(String code) {
        return Arrays.stream(Intervention.values()).filter(i -> i.name().equals(code)).findFirst()
                .map(i -> new InterventionEntry(i.name(), i.label(), i.ordinal(), i.invasive(), i.equipmentType()));
    }

    /** A material used in an intervention (MEJ-18), e.g. ELASTIC_BAND ("Banda elástica"); not reservable. */
    public static Optional<Entry> material(String code) {
        return Arrays.stream(Material.values()).filter(m -> m.name().equals(code)).findFirst()
                .map(m -> new Entry(m.name(), m.label(), m.ordinal(), false));
    }

    /** A template of a home exercise, e.g. GLUTE_BRIDGE ("Puente de glúteos"). */
    public static Optional<Entry> homeExercise(String code) {
        return Arrays.stream(HomeExercise.values()).filter(e -> e.name().equals(code)).findFirst()
                .map(e -> new Entry(e.name(), e.label(), e.ordinal(), false));
    }

}
