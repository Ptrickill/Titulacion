package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.shared.domain.EquipmentType;

/**
 * Catalogs of the diagnosis and the plan (MEJ-08, tab "Diagnóstico y plan"): a subset of the ICF of the World Health
 * Organization (CC BY-NC-SA 3.0 IGO, academic and non-commercial use; attribution in {@code docs/compliance/lopdp.md}),
 * the interventions with the equipment they need (MEJ-12) and the templates of the SMART goals.
 */
public final class PlanCatalog {

    private PlanCatalog() {
    }

    /** The three components of the physiotherapy diagnosis with the ICF. */
    public enum IcfComponent implements CatalogOption {
        IMPAIRMENT("Deficiencias"),
        ACTIVITY_LIMITATION("Limitaciones de la actividad"),
        PARTICIPATION_RESTRICTION("Restricciones de la participación");

        private final String label;

        IcfComponent(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** ICF categories with their code (b: body functions, s: structures, d: activities and participation). */
    public enum IcfItem implements CatalogOption {
        B280(IcfComponent.IMPAIRMENT, "b280", "Sensación de dolor"),
        B710(IcfComponent.IMPAIRMENT, "b710", "Movilidad de las articulaciones"),
        B715(IcfComponent.IMPAIRMENT, "b715", "Estabilidad de las articulaciones"),
        B730(IcfComponent.IMPAIRMENT, "b730", "Fuerza muscular"),
        B735(IcfComponent.IMPAIRMENT, "b735", "Tono muscular"),
        B740(IcfComponent.IMPAIRMENT, "b740", "Resistencia muscular"),
        B760(IcfComponent.IMPAIRMENT, "b760", "Control de los movimientos voluntarios"),
        B770(IcfComponent.IMPAIRMENT, "b770", "Patrón de la marcha"),
        B134(IcfComponent.IMPAIRMENT, "b134", "Sueño"),
        B455(IcfComponent.IMPAIRMENT, "b455", "Tolerancia al ejercicio"),
        S730(IcfComponent.IMPAIRMENT, "s730", "Estructura de la extremidad superior"),
        S750(IcfComponent.IMPAIRMENT, "s750", "Estructura de la extremidad inferior"),
        S760(IcfComponent.IMPAIRMENT, "s760", "Estructura del tronco"),
        D410(IcfComponent.ACTIVITY_LIMITATION, "d410", "Cambiar las posturas corporales básicas"),
        D415(IcfComponent.ACTIVITY_LIMITATION, "d415", "Mantener la posición del cuerpo"),
        D430(IcfComponent.ACTIVITY_LIMITATION, "d430", "Levantar y llevar objetos"),
        D440(IcfComponent.ACTIVITY_LIMITATION, "d440", "Uso fino de la mano"),
        D445(IcfComponent.ACTIVITY_LIMITATION, "d445", "Uso de la mano y el brazo"),
        D450(IcfComponent.ACTIVITY_LIMITATION, "d450", "Andar"),
        D455(IcfComponent.ACTIVITY_LIMITATION, "d455", "Desplazarse (correr, saltar, gradas)"),
        D510(IcfComponent.ACTIVITY_LIMITATION, "d510", "Lavarse"),
        D540(IcfComponent.ACTIVITY_LIMITATION, "d540", "Vestirse"),
        D640(IcfComponent.PARTICIPATION_RESTRICTION, "d640", "Quehaceres de la casa"),
        D660(IcfComponent.PARTICIPATION_RESTRICTION, "d660", "Ayudar a los demás"),
        D760(IcfComponent.PARTICIPATION_RESTRICTION, "d760", "Relaciones familiares"),
        D820(IcfComponent.PARTICIPATION_RESTRICTION, "d820", "Educación escolar"),
        D850(IcfComponent.PARTICIPATION_RESTRICTION, "d850", "Trabajo remunerado"),
        D910(IcfComponent.PARTICIPATION_RESTRICTION, "d910", "Vida comunitaria"),
        D920(IcfComponent.PARTICIPATION_RESTRICTION, "d920", "Recreación y ocio");

        private final IcfComponent component;
        private final String code;
        private final String title;

        IcfItem(IcfComponent component, String code, String title) {
            this.component = component;
            this.code = code;
            this.title = title;
        }

        public IcfComponent component() {
            return component;
        }

        /** The ICF code, e.g. b280; it is what the database keeps. */
        public String code() {
            return code;
        }

        public String title() {
            return title;
        }

        @Override
        public String label() {
            return code + " " + title;
        }

        public static IcfItem fromCode(String code) {
            for (IcfItem item : values()) {
                if (item.code.equals(code)) {
                    return item;
                }
            }
            throw new IllegalArgumentException("Unknown ICF code");
        }
    }

    /**
     * Interventions of the plan and of the sessions (MEJ-10), with the type of equipment they need (MEJ-12) and
     * whether they are invasive (dry needling needs the clinical consent of the procedure).
     */
    public enum Intervention implements CatalogOption {
        MANUAL_THERAPY("Terapia manual", null, false),
        THERAPEUTIC_EXERCISE("Ejercicio terapéutico", null, false),
        TENS("TENS / electroterapia", EquipmentType.ELECTROTHERAPY, false),
        ULTRASOUND("Ultrasonido", EquipmentType.ULTRASOUND, false),
        LASER("Láser", EquipmentType.LASER, false),
        MAGNETOTHERAPY("Magnetoterapia", EquipmentType.MAGNETOTHERAPY, false),
        CRYOTHERAPY("Crioterapia", EquipmentType.CRYOTHERAPY, false),
        THERMOTHERAPY("Termoterapia", EquipmentType.THERMOTHERAPY, false),
        TRACTION("Tracción", EquipmentType.TRACTION, false),
        KINESIO_TAPING("Vendaje neuromuscular", null, false),
        DRY_NEEDLING("Punción seca", null, true),
        EDUCATION("Educación al paciente", null, false);

        private final String label;
        private final EquipmentType equipmentType;
        private final boolean invasive;

        Intervention(String label, EquipmentType equipmentType, boolean invasive) {
            this.label = label;
            this.equipmentType = equipmentType;
            this.invasive = invasive;
        }

        @Override
        public String label() {
            return label;
        }

        /** The type of equipment it needs, or null. */
        public EquipmentType equipmentType() {
            return equipmentType;
        }

        public boolean invasive() {
            return invasive;
        }
    }

    public enum GoalTerm implements CatalogOption {
        SHORT("Corto plazo"),
        LONG("Largo plazo");

        private final String label;

        GoalTerm(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** What a goal measures. */
    public enum GoalMetric implements CatalogOption {
        PAIN_SCORE("EVA"),
        ROM_DEGREES("Grados de movimiento"),
        SCALE_SCORE("Puntaje de escala"),
        OTHER("Otra");

        private final String label;

        GoalMetric(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Templates of goals; a goal without a template has its own short text. */
    public enum GoalTemplate implements CatalogOption {
        REDUCE_PAIN("Reducir el dolor", GoalMetric.PAIN_SCORE),
        IMPROVE_RANGE_OF_MOTION("Mejorar el rango de movimiento", GoalMetric.ROM_DEGREES),
        IMPROVE_FUNCTION("Mejorar la función (escala)", GoalMetric.SCALE_SCORE),
        RETURN_TO_WORK("Reintegrarse al trabajo", GoalMetric.OTHER),
        RETURN_TO_SPORT("Volver al deporte", GoalMetric.OTHER),
        WALK_WITHOUT_AIDS("Caminar sin ayudas técnicas", GoalMetric.OTHER),
        DAILY_LIFE_INDEPENDENCE("Independencia en las actividades diarias", GoalMetric.OTHER);

        private final String label;
        private final GoalMetric metric;

        GoalTemplate(String label, GoalMetric metric) {
            this.label = label;
            this.metric = metric;
        }

        @Override
        public String label() {
            return label;
        }

        public GoalMetric metric() {
            return metric;
        }
    }

    /**
     * Generic templates of home exercises (MEJ-10), with their own short text and the region they work; the session
     * sets the dose (sets, repetitions and times per day). To be validated by the clinic
     * ({@code docs/clinical/validacion-clinica.md}).
     */
    public enum HomeExercise implements CatalogOption {
        CHIN_TUCK(ExaminationCatalog.BodyRegion.CERVICAL, "Retracción cervical"),
        NECK_ISOMETRICS(ExaminationCatalog.BodyRegion.CERVICAL, "Isométricos de cuello"),
        SCAPULAR_RETRACTION(ExaminationCatalog.BodyRegion.SHOULDER, "Retracción escapular"),
        SHOULDER_PENDULUM(ExaminationCatalog.BodyRegion.SHOULDER, "Péndulo de hombro"),
        WALL_SLIDE(ExaminationCatalog.BodyRegion.SHOULDER, "Deslizamiento del brazo en la pared"),
        BAND_EXTERNAL_ROTATION(ExaminationCatalog.BodyRegion.SHOULDER, "Rotación externa con banda elástica"),
        WRIST_FLEXOR_STRETCH(ExaminationCatalog.BodyRegion.WRIST_HAND, "Estiramiento de flexores de muñeca"),
        BALL_SQUEEZE(ExaminationCatalog.BodyRegion.WRIST_HAND, "Apretar una pelota blanda"),
        PELVIC_TILT(ExaminationCatalog.BodyRegion.THORACOLUMBAR, "Basculación pélvica acostado"),
        SPINE_FLEXION_EXTENSION(ExaminationCatalog.BodyRegion.THORACOLUMBAR,
                "Flexión y extensión de espalda en cuatro apoyos"),
        GLUTE_BRIDGE(ExaminationCatalog.BodyRegion.HIP_PELVIS, "Puente de glúteos"),
        OPPOSITE_ARM_LEG_RAISE(ExaminationCatalog.BodyRegion.THORACOLUMBAR,
                "Elevar brazo y pierna opuestos en cuatro apoyos"),
        KNEE_TO_CHEST(ExaminationCatalog.BodyRegion.HIP_PELVIS, "Rodilla al pecho"),
        QUADRICEPS_SET(ExaminationCatalog.BodyRegion.KNEE, "Contracción isométrica de cuádriceps"),
        STRAIGHT_LEG_RAISE(ExaminationCatalog.BodyRegion.KNEE, "Elevación de la pierna recta"),
        HEEL_SLIDE(ExaminationCatalog.BodyRegion.KNEE, "Deslizamiento del talón"),
        SIT_TO_STAND(ExaminationCatalog.BodyRegion.KNEE, "Sentarse y pararse de una silla"),
        HAMSTRING_STRETCH(ExaminationCatalog.BodyRegion.KNEE, "Estiramiento de isquiotibiales"),
        CALF_RAISE(ExaminationCatalog.BodyRegion.ANKLE_FOOT, "Elevación de talones"),
        ANKLE_PUMPS(ExaminationCatalog.BodyRegion.ANKLE_FOOT, "Bombeo de tobillo"),
        SINGLE_LEG_BALANCE(ExaminationCatalog.BodyRegion.ANKLE_FOOT, "Equilibrio sobre un pie");

        private final ExaminationCatalog.BodyRegion region;
        private final String label;

        HomeExercise(ExaminationCatalog.BodyRegion region, String label) {
            this.region = region;
            this.label = label;
        }

        public ExaminationCatalog.BodyRegion region() {
            return region;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum GoalStatus implements CatalogOption {
        IN_PROGRESS("En curso"),
        ACHIEVED("Logrado");

        private final String label;

        GoalStatus(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

}
