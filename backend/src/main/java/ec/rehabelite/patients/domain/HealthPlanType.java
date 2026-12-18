package ec.rehabelite.patients.domain;

/** The type of plan of a patient insured by {@link HealthInsurer#BMI_IGUALAS} (MEJ-17). */
public enum HealthPlanType {

    INDIVIDUAL("Individual"),
    CORPORATE("Corporativo");

    private final String label;

    HealthPlanType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
