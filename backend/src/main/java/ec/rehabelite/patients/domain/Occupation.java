package ec.rehabelite.patients.domain;

/**
 * Occupation of a patient (MEJ-14): a closed list grouped by the major groups of the International Standard
 * Classification of Occupations (ISCO-08, "CIUO-08" in Spanish, ILO), which INEC uses in its surveys, plus the usual
 * situations without a paid occupation and {@link #OTHER} with a short text. The codes are stored
 * ({@code patients.occupation_code}); the labels are shown. The frontend has the same list in the same order
 * ({@code shared/people/occupations.ts}, compared by {@code OccupationCatalogTests}).
 */
public enum Occupation {

    ARMED_FORCES(Group.ARMED_FORCES, "Fuerzas Armadas"),
    MANAGER(Group.MANAGERS, "Director o gerente"),
    HEALTH_PROFESSIONAL(Group.PROFESSIONALS, "Profesional de la salud"),
    TEACHER(Group.PROFESSIONALS, "Docente"),
    ENGINEER_OR_ARCHITECT(Group.PROFESSIONALS, "Ingeniero o arquitecto"),
    LAWYER(Group.PROFESSIONALS, "Abogado"),
    ACCOUNTANT_OR_ADMINISTRATOR(Group.PROFESSIONALS, "Contador o administrador"),
    IT_PROFESSIONAL(Group.PROFESSIONALS, "Profesional de tecnologías de la información"),
    OTHER_PROFESSIONAL(Group.PROFESSIONALS, "Otro profesional"),
    TECHNICIAN(Group.TECHNICIANS, "Técnico de nivel medio"),
    ATHLETE(Group.TECHNICIANS, "Deportista"),
    OFFICE_CLERK(Group.CLERICAL_SUPPORT, "Oficinista o personal administrativo"),
    SALESPERSON(Group.SERVICE_AND_SALES, "Comerciante o vendedor"),
    SERVICE_WORKER(Group.SERVICE_AND_SALES, "Trabajador de servicios"),
    POLICE_OR_SECURITY(Group.SERVICE_AND_SALES, "Policía o guardia de seguridad"),
    CAREGIVER(Group.SERVICE_AND_SALES, "Cuidador de personas"),
    FARMER_OR_FISHER(Group.AGRICULTURE, "Agricultor, ganadero o pescador"),
    CONSTRUCTION_WORKER(Group.CRAFT_AND_TRADES, "Albañil o trabajador de la construcción"),
    MECHANIC(Group.CRAFT_AND_TRADES, "Mecánico"),
    CRAFT_WORKER(Group.CRAFT_AND_TRADES, "Artesano u operario"),
    PROFESSIONAL_DRIVER(Group.OPERATORS, "Chofer profesional"),
    MACHINE_OPERATOR(Group.OPERATORS, "Operador de maquinaria"),
    CLEANER_OR_DOMESTIC_WORKER(Group.ELEMENTARY, "Trabajador de limpieza o doméstico"),
    LABORER(Group.ELEMENTARY, "Jornalero o peón"),
    STUDENT(Group.NOT_PAID, "Estudiante"),
    HOMEMAKER(Group.NOT_PAID, "Trabajo del hogar no remunerado"),
    RETIRED(Group.NOT_PAID, "Jubilado o pensionista"),
    UNEMPLOYED(Group.NOT_PAID, "Desempleado"),
    CHILD(Group.NOT_PAID, "No aplica (niño o niña)"),
    OTHER(Group.OTHER, "Otra");

    public static final int OTHER_MIN_LENGTH = 2;
    public static final int OTHER_MAX_LENGTH = 60;
    public static final String OTHER_MESSAGE = "Escriba la ocupación (de 2 a 60 caracteres).";

    private final Group group;
    private final String label;

    Occupation(Group group, String label) {
        this.group = group;
        this.label = label;
    }

    public Group group() {
        return group;
    }

    public String label() {
        return label;
    }

    /** Whether the text of "Otra" is right for this code: required (2 to 60) with OTHER, absent otherwise. */
    public boolean acceptsOther(String other) {
        String text = other == null ? "" : other.strip();
        return this == OTHER
                ? text.length() >= OTHER_MIN_LENGTH && text.length() <= OTHER_MAX_LENGTH
                : text.isEmpty();
    }

    /** Major groups of ISCO-08 (with their code), the situations without a paid occupation and "Otra". */
    public enum Group {
        ARMED_FORCES("0", "Ocupaciones militares"),
        MANAGERS("1", "Directores y gerentes"),
        PROFESSIONALS("2", "Profesionales científicos e intelectuales"),
        TECHNICIANS("3", "Técnicos y profesionales de nivel medio"),
        CLERICAL_SUPPORT("4", "Personal de apoyo administrativo"),
        SERVICE_AND_SALES("5", "Trabajadores de los servicios y vendedores"),
        AGRICULTURE("6", "Agricultores y trabajadores calificados agropecuarios, forestales y pesqueros"),
        CRAFT_AND_TRADES("7", "Oficiales, operarios y artesanos"),
        OPERATORS("8", "Operadores de instalaciones y máquinas y ensambladores"),
        ELEMENTARY("9", "Ocupaciones elementales"),
        NOT_PAID(null, "Sin ocupación remunerada"),
        OTHER(null, "Otra");

        private final String isco08Code;
        private final String label;

        Group(String isco08Code, String label) {
            this.isco08Code = isco08Code;
            this.label = label;
        }

        /** The ISCO-08 major group, or null outside the classification. */
        public String isco08Code() {
            return isco08Code;
        }

        public String label() {
            return label;
        }
    }

}
