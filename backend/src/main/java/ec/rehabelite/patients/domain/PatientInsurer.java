package ec.rehabelite.patients.domain;

import java.util.Objects;

/**
 * The private insurer of a patient with health insurance (MEJ-17): a code of {@link HealthInsurer}, the short text of
 * {@link HealthInsurer#OTHER} (2 to 60 characters, only with it) and the type of plan of
 * {@link HealthInsurer#BMI_IGUALAS} (required with it, absent otherwise). The text is stored without extra spaces;
 * a text or a plan sent with another insurer is dropped (the request validation already reports it).
 */
public record PatientInsurer(HealthInsurer insurer, String other, HealthPlanType planType) {

    public static final String REQUIRED = "Elija la aseguradora o la compañía de medicina prepagada.";
    public static final String WITHOUT_INSURANCE = "Sin seguro de salud no se indica una aseguradora.";
    public static final String OTHER_MESSAGE = "Escriba la aseguradora (de 2 a 60 caracteres).";
    public static final String OTHER_NOT_ALLOWED = "Escriba la aseguradora solo si eligió \"Otra (especifique)\".";
    public static final String PLAN_TYPE_REQUIRED =
            "Elija el tipo de plan de BMI Igualas Médicas: Individual o Corporativo.";
    public static final String PLAN_TYPE_NOT_ALLOWED = "El tipo de plan solo se indica para BMI Igualas Médicas.";

    public PatientInsurer {
        Objects.requireNonNull(insurer, "insurer");
        other = insurer == HealthInsurer.OTHER ? collapse(other) : null;
        planType = insurer.needsPlanType() ? planType : null;
    }

    /** The insurer of the stored columns, or null without one (no insurance, or registered before MEJ-17). */
    public static PatientInsurer of(HealthInsurer insurer, String other, HealthPlanType planType) {
        return insurer == null ? null : new PatientInsurer(insurer, other, planType);
    }

    /** Whether the text of "Otra" is right for this insurer: required (2 to 60) with OTHER, absent otherwise. */
    public static boolean acceptsOther(HealthInsurer insurer, String other) {
        String text = other == null ? "" : other.strip();
        return insurer == HealthInsurer.OTHER
                ? text.length() >= HealthInsurer.OTHER_MIN_LENGTH && text.length() <= HealthInsurer.OTHER_MAX_LENGTH
                : text.isEmpty();
    }

    /** Whether the insurer has everything it needs: the text of "Otra" and the plan of BMI. */
    public boolean isComplete() {
        return acceptsOther(insurer, other) && (!insurer.needsPlanType() || planType != null);
    }

    /**
     * The insurer as shown: its name and, for BMI, its plan ("BMI Igualas Médicas (Corporativo)"), or the text of
     * "Otra".
     */
    public String label() {
        if (insurer == HealthInsurer.OTHER) {
            return other;
        }
        return planType == null ? insurer.label() : insurer.label() + " (" + planType.label() + ")";
    }

    /** Never print the text of "Otra", e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientInsurer[" + insurer + "]";
    }

    private static String collapse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip().replaceAll("\\s+", " ");
    }

}
