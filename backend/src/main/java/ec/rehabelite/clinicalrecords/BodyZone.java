package ec.rehabelite.clinicalrecords;

import java.util.Locale;

/**
 * An anatomical zone of the body chart (MEJ-09): its code, the view of the silhouette it is drawn on (front or back),
 * its region and side, and its Spanish label. The silhouette of the frontend draws one shape per zone with the same
 * code ({@code frontend/src/app/shared/body-chart/body-zones.ts}); {@code BodyZoneCatalogTests} checks that both lists
 * match. The pain maps of the assessment and of the sessions keep the code, and MEJ-11 links an exam to a zone.
 * <p>
 * A closed catalog without free text, so the codes are not encrypted (justified in {@code docs/compliance/lopdp.md}).
 */
public enum BodyZone {

    // Front view
    HEAD_FRONT(View.FRONT, Region.HEAD_NECK, Side.NONE, "Cabeza y cara"),
    NECK_FRONT(View.FRONT, Region.HEAD_NECK, Side.NONE, "Cuello (anterior)"),
    SHOULDER_FRONT_RIGHT(View.FRONT, Region.SHOULDER_ARM, Side.RIGHT, "Hombro derecho (anterior)"),
    SHOULDER_FRONT_LEFT(View.FRONT, Region.SHOULDER_ARM, Side.LEFT, "Hombro izquierdo (anterior)"),
    CHEST_RIGHT(View.FRONT, Region.THORAX, Side.RIGHT, "Pecho derecho"),
    CHEST_LEFT(View.FRONT, Region.THORAX, Side.LEFT, "Pecho izquierdo"),
    ABDOMEN_UPPER(View.FRONT, Region.ABDOMEN, Side.NONE, "Abdomen superior"),
    ABDOMEN_LOWER(View.FRONT, Region.ABDOMEN, Side.NONE, "Abdomen inferior"),
    ARM_FRONT_RIGHT(View.FRONT, Region.SHOULDER_ARM, Side.RIGHT, "Brazo derecho (anterior)"),
    ARM_FRONT_LEFT(View.FRONT, Region.SHOULDER_ARM, Side.LEFT, "Brazo izquierdo (anterior)"),
    ELBOW_FRONT_RIGHT(View.FRONT, Region.ELBOW_FOREARM, Side.RIGHT, "Pliegue del codo derecho"),
    ELBOW_FRONT_LEFT(View.FRONT, Region.ELBOW_FOREARM, Side.LEFT, "Pliegue del codo izquierdo"),
    FOREARM_FRONT_RIGHT(View.FRONT, Region.ELBOW_FOREARM, Side.RIGHT, "Antebrazo derecho (anterior)"),
    FOREARM_FRONT_LEFT(View.FRONT, Region.ELBOW_FOREARM, Side.LEFT, "Antebrazo izquierdo (anterior)"),
    HAND_PALM_RIGHT(View.FRONT, Region.WRIST_HAND, Side.RIGHT, "Muñeca y palma derechas"),
    HAND_PALM_LEFT(View.FRONT, Region.WRIST_HAND, Side.LEFT, "Muñeca y palma izquierdas"),
    HIP_GROIN_RIGHT(View.FRONT, Region.HIP_PELVIS, Side.RIGHT, "Cadera e ingle derechas"),
    HIP_GROIN_LEFT(View.FRONT, Region.HIP_PELVIS, Side.LEFT, "Cadera e ingle izquierdas"),
    THIGH_FRONT_RIGHT(View.FRONT, Region.THIGH_KNEE, Side.RIGHT, "Muslo derecho (anterior)"),
    THIGH_FRONT_LEFT(View.FRONT, Region.THIGH_KNEE, Side.LEFT, "Muslo izquierdo (anterior)"),
    KNEE_FRONT_RIGHT(View.FRONT, Region.THIGH_KNEE, Side.RIGHT, "Rodilla derecha"),
    KNEE_FRONT_LEFT(View.FRONT, Region.THIGH_KNEE, Side.LEFT, "Rodilla izquierda"),
    LEG_FRONT_RIGHT(View.FRONT, Region.LEG_FOOT, Side.RIGHT, "Pierna derecha (anterior)"),
    LEG_FRONT_LEFT(View.FRONT, Region.LEG_FOOT, Side.LEFT, "Pierna izquierda (anterior)"),
    FOOT_RIGHT(View.FRONT, Region.LEG_FOOT, Side.RIGHT, "Tobillo y pie derechos"),
    FOOT_LEFT(View.FRONT, Region.LEG_FOOT, Side.LEFT, "Tobillo y pie izquierdos"),

    // Back view
    HEAD_BACK(View.BACK, Region.HEAD_NECK, Side.NONE, "Cabeza (posterior)"),
    NECK_BACK(View.BACK, Region.SPINE, Side.NONE, "Columna cervical"),
    SCAPULA_RIGHT(View.BACK, Region.SHOULDER_ARM, Side.RIGHT, "Hombro y escápula derechos (posterior)"),
    SCAPULA_LEFT(View.BACK, Region.SHOULDER_ARM, Side.LEFT, "Hombro y escápula izquierdos (posterior)"),
    THORACIC_SPINE(View.BACK, Region.SPINE, Side.NONE, "Columna dorsal"),
    LUMBAR_SPINE(View.BACK, Region.SPINE, Side.NONE, "Columna lumbar"),
    SACRUM(View.BACK, Region.SPINE, Side.NONE, "Sacro y cóccix"),
    ARM_BACK_RIGHT(View.BACK, Region.SHOULDER_ARM, Side.RIGHT, "Brazo derecho (posterior)"),
    ARM_BACK_LEFT(View.BACK, Region.SHOULDER_ARM, Side.LEFT, "Brazo izquierdo (posterior)"),
    ELBOW_BACK_RIGHT(View.BACK, Region.ELBOW_FOREARM, Side.RIGHT, "Codo derecho (posterior)"),
    ELBOW_BACK_LEFT(View.BACK, Region.ELBOW_FOREARM, Side.LEFT, "Codo izquierdo (posterior)"),
    FOREARM_BACK_RIGHT(View.BACK, Region.ELBOW_FOREARM, Side.RIGHT, "Antebrazo derecho (posterior)"),
    FOREARM_BACK_LEFT(View.BACK, Region.ELBOW_FOREARM, Side.LEFT, "Antebrazo izquierdo (posterior)"),
    HAND_BACK_RIGHT(View.BACK, Region.WRIST_HAND, Side.RIGHT, "Muñeca y dorso de la mano derechos"),
    HAND_BACK_LEFT(View.BACK, Region.WRIST_HAND, Side.LEFT, "Muñeca y dorso de la mano izquierdos"),
    BUTTOCK_RIGHT(View.BACK, Region.HIP_PELVIS, Side.RIGHT, "Glúteo derecho"),
    BUTTOCK_LEFT(View.BACK, Region.HIP_PELVIS, Side.LEFT, "Glúteo izquierdo"),
    THIGH_BACK_RIGHT(View.BACK, Region.THIGH_KNEE, Side.RIGHT, "Muslo derecho (posterior)"),
    THIGH_BACK_LEFT(View.BACK, Region.THIGH_KNEE, Side.LEFT, "Muslo izquierdo (posterior)"),
    KNEE_BACK_RIGHT(View.BACK, Region.THIGH_KNEE, Side.RIGHT, "Hueco poplíteo derecho"),
    KNEE_BACK_LEFT(View.BACK, Region.THIGH_KNEE, Side.LEFT, "Hueco poplíteo izquierdo"),
    CALF_RIGHT(View.BACK, Region.LEG_FOOT, Side.RIGHT, "Pantorrilla derecha"),
    CALF_LEFT(View.BACK, Region.LEG_FOOT, Side.LEFT, "Pantorrilla izquierda"),
    HEEL_RIGHT(View.BACK, Region.LEG_FOOT, Side.RIGHT, "Talón y tendón de Aquiles derechos"),
    HEEL_LEFT(View.BACK, Region.LEG_FOOT, Side.LEFT, "Talón y tendón de Aquiles izquierdos");

    private final View view;
    private final Region region;
    private final Side side;
    private final String label;

    BodyZone(View view, Region region, Side side, String label) {
        this.view = view;
        this.region = region;
        this.side = side;
        this.label = label;
    }

    public View view() {
        return view;
    }

    public Region region() {
        return region;
    }

    public Side side() {
        return side;
    }

    public String label() {
        return label;
    }

    /** The label with its view, e.g. "Rodilla izquierda (frente)", for texts that list zones of both views. */
    public String labelWithView() {
        return label + " (" + view.label().toLowerCase(Locale.ROOT) + ")";
    }

    /** The view of the silhouette a zone is drawn on. */
    public enum View {
        FRONT("Frente"),
        BACK("Espalda");

        private final String label;

        View(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The anatomical region of a zone, to group them (the list of zones, MEJ-11). */
    public enum Region {
        HEAD_NECK("Cabeza y cuello"),
        SPINE("Columna"),
        SHOULDER_ARM("Hombro y brazo"),
        ELBOW_FOREARM("Codo y antebrazo"),
        WRIST_HAND("Muñeca y mano"),
        THORAX("Tórax"),
        ABDOMEN("Abdomen"),
        HIP_PELVIS("Cadera y pelvis"),
        THIGH_KNEE("Muslo y rodilla"),
        LEG_FOOT("Pierna, tobillo y pie");

        private final String label;

        Region(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The side of the patient (not of the viewer); NONE for a zone on the midline. */
    public enum Side {
        RIGHT("Derecho"),
        LEFT("Izquierdo"),
        NONE("Central");

        private final String label;

        Side(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

}
