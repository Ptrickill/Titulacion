package ec.rehabelite.clinicalrecords.domain.assessment;

import java.math.BigDecimal;
import java.util.List;

/**
 * Catalogs of the physical examination and the functional scales (MEJ-08, tabs "Exploración" and "Escalas
 * funcionales"). The normal ranges, the bands and the minimal important changes are reference values listed in
 * {@code docs/clinical/validacion-clinica.md} with their source, to be validated by the clinic.
 */
public final class ExaminationCatalog {

    private ExaminationCatalog() {
    }

    public enum AssessmentKind implements CatalogOption {
        INITIAL("Valoración inicial"),
        REASSESSMENT("Reevaluación");

        private final String label;

        AssessmentKind(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Side of a measurement; NONE for the spine and the trunk. */
    public enum BodySide implements CatalogOption {
        LEFT("Izquierdo"),
        RIGHT("Derecho"),
        NONE("Sin lado");

        private final String label;

        BodySide(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum BodyRegion implements CatalogOption {
        CERVICAL("Columna cervical"),
        SHOULDER("Hombro"),
        ELBOW("Codo"),
        FOREARM("Antebrazo"),
        WRIST_HAND("Muñeca y mano"),
        THORACOLUMBAR("Columna dorsolumbar"),
        HIP_PELVIS("Cadera y pelvis"),
        KNEE("Rodilla"),
        ANKLE_FOOT("Tobillo y pie");

        private final String label;

        BodyRegion(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum FindingGroup implements CatalogOption {
        POSTURE("Postura"),
        PALPATION("Palpación");

        private final String label;

        FindingGroup(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Findings of the inspection of the posture and of the palpation, as chips. */
    public enum PhysicalFinding implements CatalogOption {
        FORWARD_HEAD(FindingGroup.POSTURE, "Cabeza adelantada"),
        ROUNDED_SHOULDERS(FindingGroup.POSTURE, "Hombros adelantados"),
        THORACIC_HYPERKYPHOSIS(FindingGroup.POSTURE, "Hipercifosis dorsal"),
        LUMBAR_HYPERLORDOSIS(FindingGroup.POSTURE, "Hiperlordosis lumbar"),
        LUMBAR_FLATTENING(FindingGroup.POSTURE, "Rectificación lumbar"),
        SCOLIOSIS(FindingGroup.POSTURE, "Escoliosis"),
        PELVIC_TILT(FindingGroup.POSTURE, "Báscula pélvica"),
        GENU_VALGUM(FindingGroup.POSTURE, "Genu valgo"),
        GENU_VARUM(FindingGroup.POSTURE, "Genu varo"),
        FLAT_FOOT(FindingGroup.POSTURE, "Pie plano"),
        ANTALGIC_POSTURE(FindingGroup.POSTURE, "Postura antiálgica"),
        TENDERNESS(FindingGroup.PALPATION, "Dolor a la palpación"),
        MUSCLE_SPASM(FindingGroup.PALPATION, "Contractura muscular"),
        TRIGGER_POINTS(FindingGroup.PALPATION, "Puntos gatillo"),
        EDEMA(FindingGroup.PALPATION, "Edema"),
        WARMTH(FindingGroup.PALPATION, "Aumento de temperatura"),
        CREPITUS(FindingGroup.PALPATION, "Crepitación"),
        SOFT_TISSUE_RESTRICTION(FindingGroup.PALPATION, "Restricción de tejidos blandos");

        private final FindingGroup group;
        private final String label;

        PhysicalFinding(FindingGroup group, String label) {
            this.group = group;
            this.label = label;
        }

        public FindingGroup group() {
            return group;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /**
     * Movements of the goniometry with their normal range in degrees (American Academy of Orthopaedic Surgeons, to be
     * validated). A movement whose normal is 0° (elbow and knee extension) shows the deficit, not a percentage.
     */
    public enum RomMovement implements CatalogOption {
        CERVICAL_FLEXION(BodyRegion.CERVICAL, "Flexión", 45, false),
        CERVICAL_EXTENSION(BodyRegion.CERVICAL, "Extensión", 45, false),
        CERVICAL_LATERAL_FLEXION(BodyRegion.CERVICAL, "Inclinación lateral", 45, true),
        CERVICAL_ROTATION(BodyRegion.CERVICAL, "Rotación", 60, true),
        SHOULDER_FLEXION(BodyRegion.SHOULDER, "Flexión", 180, true),
        SHOULDER_EXTENSION(BodyRegion.SHOULDER, "Extensión", 60, true),
        SHOULDER_ABDUCTION(BodyRegion.SHOULDER, "Abducción", 180, true),
        SHOULDER_INTERNAL_ROTATION(BodyRegion.SHOULDER, "Rotación interna", 70, true),
        SHOULDER_EXTERNAL_ROTATION(BodyRegion.SHOULDER, "Rotación externa", 90, true),
        ELBOW_FLEXION(BodyRegion.ELBOW, "Flexión", 150, true),
        ELBOW_EXTENSION(BodyRegion.ELBOW, "Extensión", 0, true),
        FOREARM_PRONATION(BodyRegion.FOREARM, "Pronación", 80, true),
        FOREARM_SUPINATION(BodyRegion.FOREARM, "Supinación", 80, true),
        WRIST_FLEXION(BodyRegion.WRIST_HAND, "Flexión", 80, true),
        WRIST_EXTENSION(BodyRegion.WRIST_HAND, "Extensión", 70, true),
        WRIST_RADIAL_DEVIATION(BodyRegion.WRIST_HAND, "Desviación radial", 20, true),
        WRIST_ULNAR_DEVIATION(BodyRegion.WRIST_HAND, "Desviación cubital", 30, true),
        TRUNK_FLEXION(BodyRegion.THORACOLUMBAR, "Flexión", 80, false),
        TRUNK_EXTENSION(BodyRegion.THORACOLUMBAR, "Extensión", 25, false),
        TRUNK_LATERAL_FLEXION(BodyRegion.THORACOLUMBAR, "Inclinación lateral", 35, true),
        TRUNK_ROTATION(BodyRegion.THORACOLUMBAR, "Rotación", 45, true),
        HIP_FLEXION(BodyRegion.HIP_PELVIS, "Flexión", 120, true),
        HIP_EXTENSION(BodyRegion.HIP_PELVIS, "Extensión", 30, true),
        HIP_ABDUCTION(BodyRegion.HIP_PELVIS, "Abducción", 45, true),
        HIP_ADDUCTION(BodyRegion.HIP_PELVIS, "Aducción", 30, true),
        HIP_INTERNAL_ROTATION(BodyRegion.HIP_PELVIS, "Rotación interna", 45, true),
        HIP_EXTERNAL_ROTATION(BodyRegion.HIP_PELVIS, "Rotación externa", 45, true),
        KNEE_FLEXION(BodyRegion.KNEE, "Flexión", 135, true),
        KNEE_EXTENSION(BodyRegion.KNEE, "Extensión", 0, true),
        ANKLE_DORSIFLEXION(BodyRegion.ANKLE_FOOT, "Dorsiflexión", 20, true),
        ANKLE_PLANTARFLEXION(BodyRegion.ANKLE_FOOT, "Flexión plantar", 50, true),
        ANKLE_INVERSION(BodyRegion.ANKLE_FOOT, "Inversión", 35, true),
        ANKLE_EVERSION(BodyRegion.ANKLE_FOOT, "Eversión", 15, true);

        private final BodyRegion region;
        private final String label;
        private final int normalDegrees;
        private final boolean sided;

        RomMovement(BodyRegion region, String label, int normalDegrees, boolean sided) {
            this.region = region;
            this.label = label;
            this.normalDegrees = normalDegrees;
            this.sided = sided;
        }

        public BodyRegion region() {
            return region;
        }

        @Override
        public String label() {
            return label;
        }

        public int normalDegrees() {
            return normalDegrees;
        }

        public boolean sided() {
            return sided;
        }
    }

    /** Muscle groups of the Daniels scale (0 to 5). */
    public enum MuscleGroup implements CatalogOption {
        CERVICAL_FLEXORS(BodyRegion.CERVICAL, "Flexores cervicales", false),
        CERVICAL_EXTENSORS(BodyRegion.CERVICAL, "Extensores cervicales", false),
        SHOULDER_FLEXORS(BodyRegion.SHOULDER, "Flexores de hombro", true),
        SHOULDER_ABDUCTORS(BodyRegion.SHOULDER, "Abductores de hombro", true),
        SHOULDER_EXTERNAL_ROTATORS(BodyRegion.SHOULDER, "Rotadores externos de hombro", true),
        SHOULDER_INTERNAL_ROTATORS(BodyRegion.SHOULDER, "Rotadores internos de hombro", true),
        ELBOW_FLEXORS(BodyRegion.ELBOW, "Flexores de codo", true),
        ELBOW_EXTENSORS(BodyRegion.ELBOW, "Extensores de codo", true),
        WRIST_FLEXORS(BodyRegion.WRIST_HAND, "Flexores de muñeca", true),
        WRIST_EXTENSORS(BodyRegion.WRIST_HAND, "Extensores de muñeca", true),
        GRIP(BodyRegion.WRIST_HAND, "Prensión", true),
        TRUNK_FLEXORS(BodyRegion.THORACOLUMBAR, "Flexores de tronco", false),
        TRUNK_EXTENSORS(BodyRegion.THORACOLUMBAR, "Extensores de tronco", false),
        HIP_FLEXORS(BodyRegion.HIP_PELVIS, "Flexores de cadera", true),
        HIP_EXTENSORS(BodyRegion.HIP_PELVIS, "Extensores de cadera", true),
        HIP_ABDUCTORS(BodyRegion.HIP_PELVIS, "Abductores de cadera", true),
        HIP_ADDUCTORS(BodyRegion.HIP_PELVIS, "Aductores de cadera", true),
        KNEE_EXTENSORS(BodyRegion.KNEE, "Extensores de rodilla", true),
        KNEE_FLEXORS(BodyRegion.KNEE, "Flexores de rodilla", true),
        ANKLE_DORSIFLEXORS(BodyRegion.ANKLE_FOOT, "Dorsiflexores de tobillo", true),
        ANKLE_PLANTARFLEXORS(BodyRegion.ANKLE_FOOT, "Flexores plantares de tobillo", true);

        private final BodyRegion region;
        private final String label;
        private final boolean sided;

        MuscleGroup(BodyRegion region, String label, boolean sided) {
            this.region = region;
            this.label = label;
            this.sided = sided;
        }

        public BodyRegion region() {
            return region;
        }

        @Override
        public String label() {
            return label;
        }

        public boolean sided() {
            return sided;
        }
    }

    /** Special tests by region: only their name, the procedure is the physiotherapist's knowledge. */
    public enum SpecialTest implements CatalogOption {
        SPURLING(BodyRegion.CERVICAL, "Spurling", true),
        CERVICAL_DISTRACTION(BodyRegion.CERVICAL, "Distracción cervical", false),
        NEER(BodyRegion.SHOULDER, "Neer", true),
        HAWKINS_KENNEDY(BodyRegion.SHOULDER, "Hawkins-Kennedy", true),
        JOBE(BodyRegion.SHOULDER, "Jobe (lata vacía)", true),
        SPEED(BodyRegion.SHOULDER, "Speed", true),
        DROP_ARM(BodyRegion.SHOULDER, "Brazo caído", true),
        APPREHENSION(BodyRegion.SHOULDER, "Aprehensión", true),
        COZEN(BodyRegion.ELBOW, "Cozen", true),
        MILL(BodyRegion.ELBOW, "Mill", true),
        PHALEN(BodyRegion.WRIST_HAND, "Phalen", true),
        TINEL_CARPAL(BodyRegion.WRIST_HAND, "Tinel en el carpo", true),
        FINKELSTEIN(BodyRegion.WRIST_HAND, "Finkelstein", true),
        LASEGUE(BodyRegion.THORACOLUMBAR, "Lasègue (elevación de la pierna recta)", true),
        SLUMP(BodyRegion.THORACOLUMBAR, "Slump", true),
        PRONE_INSTABILITY(BodyRegion.THORACOLUMBAR, "Inestabilidad en prono", false),
        FABER(BodyRegion.HIP_PELVIS, "FABER (Patrick)", true),
        FADIR(BodyRegion.HIP_PELVIS, "FADIR", true),
        THOMAS(BodyRegion.HIP_PELVIS, "Thomas", true),
        TRENDELENBURG(BodyRegion.HIP_PELVIS, "Trendelenburg", true),
        LACHMAN(BodyRegion.KNEE, "Lachman", true),
        ANTERIOR_DRAWER(BodyRegion.KNEE, "Cajón anterior", true),
        POSTERIOR_DRAWER(BodyRegion.KNEE, "Cajón posterior", true),
        MCMURRAY(BodyRegion.KNEE, "McMurray", true),
        VALGUS_STRESS(BodyRegion.KNEE, "Estrés en valgo", true),
        VARUS_STRESS(BodyRegion.KNEE, "Estrés en varo", true),
        ANKLE_ANTERIOR_DRAWER(BodyRegion.ANKLE_FOOT, "Cajón anterior de tobillo", true),
        THOMPSON(BodyRegion.ANKLE_FOOT, "Thompson", true);

        private final BodyRegion region;
        private final String label;
        private final boolean sided;

        SpecialTest(BodyRegion region, String label, boolean sided) {
            this.region = region;
            this.label = label;
            this.sided = sided;
        }

        public BodyRegion region() {
            return region;
        }

        @Override
        public String label() {
            return label;
        }

        public boolean sided() {
            return sided;
        }
    }

    public enum TestResult implements CatalogOption {
        POSITIVE("+"),
        NEGATIVE("−"),
        NOT_PERFORMED("No realizada");

        private final String label;

        TestResult(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** A band of interpretation of a scale, both bounds included. */
    public record ScaleBand(BigDecimal min, BigDecimal max, String label, String tone) {

        static ScaleBand of(double min, double max, String label, String tone) {
            return new ScaleBand(BigDecimal.valueOf(min), BigDecimal.valueOf(max), label, tone);
        }

        public boolean contains(BigDecimal score) {
            return score.compareTo(min) >= 0 && score.compareTo(max) <= 0;
        }
    }

    /**
     * Functional scales: only the name, the range of the score and how to read it. The questionnaires are copyrighted
     * and are never reproduced. Oswestry, NDI and Lysholm have bands with their source; QuickDASH and LEFS have none:
     * their change against the initial assessment is compared with the minimal important change of
     * {@code app.assessments} (to be validated).
     */
    public enum FunctionalScale implements CatalogOption {
        OSWESTRY("Índice de discapacidad de Oswestry (ODI)", "%", 0, 100, true, List.of(
                ScaleBand.of(0, 20, "Discapacidad mínima", "success"),
                ScaleBand.of(20.1, 40, "Discapacidad moderada", "info"),
                ScaleBand.of(40.1, 60, "Discapacidad severa", "warning"),
                ScaleBand.of(60.1, 80, "Discapacidad incapacitante", "danger"),
                ScaleBand.of(80.1, 100, "Postrado o exagerando los síntomas", "danger"))),
        NDI("Índice de discapacidad cervical (NDI)", "puntos", 0, 50, true, List.of(
                ScaleBand.of(0, 4, "Sin discapacidad", "success"),
                ScaleBand.of(4.1, 14, "Discapacidad leve", "info"),
                ScaleBand.of(14.1, 24, "Discapacidad moderada", "warning"),
                ScaleBand.of(24.1, 34, "Discapacidad severa", "danger"),
                ScaleBand.of(34.1, 50, "Discapacidad completa", "danger"))),
        QUICK_DASH("QuickDASH (miembro superior)", "puntos", 0, 100, true, List.of()),
        LEFS("Escala funcional de la extremidad inferior (LEFS)", "puntos", 0, 80, false, List.of()),
        LYSHOLM("Escala de rodilla de Lysholm", "puntos", 0, 100, false, List.of(
                ScaleBand.of(0, 64.9, "Malo", "danger"),
                ScaleBand.of(65, 83.9, "Regular", "warning"),
                ScaleBand.of(84, 94.9, "Bueno", "info"),
                ScaleBand.of(95, 100, "Excelente", "success")));

        private final String label;
        private final String unit;
        private final BigDecimal min;
        private final BigDecimal max;
        private final boolean higherIsWorse;
        private final List<ScaleBand> bands;

        FunctionalScale(String label, String unit, int min, int max, boolean higherIsWorse, List<ScaleBand> bands) {
            this.label = label;
            this.unit = unit;
            this.min = BigDecimal.valueOf(min);
            this.max = BigDecimal.valueOf(max);
            this.higherIsWorse = higherIsWorse;
            this.bands = bands;
        }

        @Override
        public String label() {
            return label;
        }

        public String unit() {
            return unit;
        }

        public BigDecimal min() {
            return min;
        }

        public BigDecimal max() {
            return max;
        }

        public boolean higherIsWorse() {
            return higherIsWorse;
        }

        public List<ScaleBand> bands() {
            return bands;
        }

        public boolean hasBands() {
            return !bands.isEmpty();
        }

        public boolean accepts(BigDecimal score) {
            return score.compareTo(min) >= 0 && score.compareTo(max) <= 0;
        }
    }

}
