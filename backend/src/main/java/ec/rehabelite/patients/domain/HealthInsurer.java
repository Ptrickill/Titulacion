package ec.rehabelite.patients.domain;

/**
 * The private health insurer of a patient (MEJ-17): a closed list of the prepaid-medicine companies whose official
 * reimbursement form was verified (Confiamed, BMI Igualas Médicas, Ecuasanitas, Inmedical) plus Saludsa, which handles
 * the reimbursement online, and {@link #OTHER} with a short text. No public social security (IESS, ISSFA, ISSPOL) and
 * no international insurer. Source and reasons in {@code docs/catalogs/aseguradoras.md}. The codes are stored
 * ({@code patients.health_insurer_code}); the labels are shown. The frontend has the same list in the same order
 * ({@code shared/people/health-insurers.ts}, compared by {@code HealthInsurerCatalogTests}).
 */
public enum HealthInsurer {

    CONFIAMED("Confiamed"),
    BMI_IGUALAS("BMI Igualas Médicas"),
    ECUASANITAS("Ecuasanitas"),
    INMEDICAL("Inmedical"),
    SALUDSA("Saludsa"),
    OTHER("Otra (especifique)");

    public static final int OTHER_MIN_LENGTH = 2;
    public static final int OTHER_MAX_LENGTH = 60;

    private final String label;

    HealthInsurer(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Only BMI Igualas Médicas asks for the type of plan: individual or corporate. */
    public boolean needsPlanType() {
        return this == BMI_IGUALAS;
    }

}
