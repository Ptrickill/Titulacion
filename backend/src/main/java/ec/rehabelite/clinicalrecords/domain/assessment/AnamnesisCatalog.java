package ec.rehabelite.clinicalrecords.domain.assessment;

/** Catalogs of the anamnesis and the flags of a treatment (MEJ-08, tabs "Anamnesis" and "Banderas"). */
public final class AnamnesisCatalog {

    private AnamnesisCatalog() {
    }

    /** Unit of the time since the pain started. */
    public enum OnsetUnit implements CatalogOption {
        DAYS("Días"),
        WEEKS("Semanas"),
        MONTHS("Meses"),
        YEARS("Años");

        private final String label;

        OnsetUnit(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** How the problem started; OTHER takes a short text. */
    public enum Mechanism implements CatalogOption {
        TRAUMATIC("Traumático"),
        INSIDIOUS("Insidioso"),
        POST_SURGICAL("Posquirúrgico"),
        OVERUSE("Sobreuso"),
        OTHER("Otro");

        private final String label;

        Mechanism(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** How the problem is evolving. */
    public enum Course implements CatalogOption {
        IMPROVING("Mejora"),
        SAME("Igual"),
        WORSENING("Empeora");

        private final String label;

        Course(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum Irritability implements CatalogOption {
        LOW("Baja"),
        MEDIUM("Media"),
        HIGH("Alta");

        private final String label;

        Irritability(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** The groups of chips of the pain behaviour. */
    public enum FactorGroup implements CatalogOption {
        AGGRAVATING("Lo agrava"),
        RELIEVING("Lo alivia"),
        DAILY_PATTERN("Patrón de 24 horas");

        private final String label;

        FactorGroup(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** What aggravates and relieves the pain and its 24-hour pattern; the OTHER options take a short text. */
    public enum PainFactor implements CatalogOption {
        SITTING(FactorGroup.AGGRAVATING, "Estar sentado"),
        STANDING(FactorGroup.AGGRAVATING, "Estar de pie"),
        WALKING(FactorGroup.AGGRAVATING, "Caminar"),
        STAIRS(FactorGroup.AGGRAVATING, "Subir o bajar gradas"),
        LIFTING(FactorGroup.AGGRAVATING, "Levantar peso"),
        BENDING(FactorGroup.AGGRAVATING, "Flexionar el tronco"),
        OVERHEAD(FactorGroup.AGGRAVATING, "Elevar el brazo"),
        COUGH_SNEEZE(FactorGroup.AGGRAVATING, "Toser o estornudar"),
        REPETITIVE_MOVEMENTS(FactorGroup.AGGRAVATING, "Movimientos repetitivos"),
        COLD_WEATHER(FactorGroup.AGGRAVATING, "Frío"),
        OTHER_AGGRAVATING(FactorGroup.AGGRAVATING, "Otro"),
        REST(FactorGroup.RELIEVING, "Reposo"),
        LOCAL_HEAT(FactorGroup.RELIEVING, "Calor local"),
        LOCAL_COLD(FactorGroup.RELIEVING, "Frío local"),
        MEDICATION(FactorGroup.RELIEVING, "Medicación"),
        GENTLE_MOVEMENT(FactorGroup.RELIEVING, "Movimiento suave"),
        POSITION_CHANGE(FactorGroup.RELIEVING, "Cambiar de posición"),
        LYING_DOWN(FactorGroup.RELIEVING, "Acostarse"),
        OTHER_RELIEVING(FactorGroup.RELIEVING, "Otro"),
        MORNING_STIFFNESS(FactorGroup.DAILY_PATTERN, "Rigidez matinal"),
        WORSE_IN_THE_MORNING(FactorGroup.DAILY_PATTERN, "Peor en la mañana"),
        WORSE_AT_THE_END_OF_THE_DAY(FactorGroup.DAILY_PATTERN, "Peor al final del día"),
        WAKES_AT_NIGHT(FactorGroup.DAILY_PATTERN, "Despierta por la noche"),
        SAME_ALL_DAY(FactorGroup.DAILY_PATTERN, "Igual todo el día"),
        DEPENDS_ON_ACTIVITY(FactorGroup.DAILY_PATTERN, "Según la actividad");

        private final FactorGroup group;
        private final String label;

        PainFactor(FactorGroup group, String label) {
            this.group = group;
            this.label = label;
        }

        public FactorGroup group() {
            return group;
        }

        @Override
        public String label() {
            return label;
        }

        /** Whether the option takes a short text ("Otro"). */
        public boolean isOther() {
            return this == OTHER_AGGRAVATING || this == OTHER_RELIEVING;
        }
    }

    public enum FlagGroup implements CatalogOption {
        RED("Banderas rojas"),
        YELLOW("Banderas amarillas");

        private final String label;

        FlagGroup(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /**
     * Red flags (a serious condition that needs a medical referral) and yellow flags (psychosocial factors), answered
     * Yes/No. The yellow ones are only for the physiotherapist: never in the portal nor in the reception's export.
     */
    public enum ClinicalFlag implements CatalogOption {
        UNEXPLAINED_WEIGHT_LOSS(FlagGroup.RED, "Pérdida de peso inexplicada"),
        FEVER(FlagGroup.RED, "Fiebre"),
        CANCER_HISTORY(FlagGroup.RED, "Antecedente de cáncer"),
        NON_MECHANICAL_NIGHT_PAIN(FlagGroup.RED, "Dolor nocturno no mecánico"),
        SPHINCTER_DYSFUNCTION(FlagGroup.RED, "Alteración de esfínteres"),
        SADDLE_ANESTHESIA(FlagGroup.RED, "Anestesia en silla de montar"),
        PROGRESSIVE_NEUROLOGICAL_DEFICIT(FlagGroup.RED, "Déficit neurológico progresivo"),
        MAJOR_TRAUMA(FlagGroup.RED, "Trauma mayor"),
        FEAR_AVOIDANCE(FlagGroup.YELLOW, "Miedo y evitación"),
        CATASTROPHIZING(FlagGroup.YELLOW, "Catastrofización"),
        LOW_RECOVERY_EXPECTATION(FlagGroup.YELLOW, "Baja expectativa de recuperación"),
        WORK_CONFLICT(FlagGroup.YELLOW, "Conflicto laboral");

        private final FlagGroup group;
        private final String label;

        ClinicalFlag(FlagGroup group, String label) {
            this.group = group;
            this.label = label;
        }

        public FlagGroup group() {
            return group;
        }

        @Override
        public String label() {
            return label;
        }

        public boolean isRed() {
            return group == FlagGroup.RED;
        }
    }

}
