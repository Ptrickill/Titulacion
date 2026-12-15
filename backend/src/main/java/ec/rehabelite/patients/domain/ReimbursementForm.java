package ec.rehabelite.patients.domain;

import ec.rehabelite.patients.ReimbursementOption;
import java.util.Optional;

/**
 * The official blank reimbursement forms of the private insurers (MEJ-21), stored unchanged under
 * {@code resources/reimbursement-forms}; their official URL, download date and version are in
 * {@code docs/catalogs/aseguradoras.md}. A form is only printed: nothing is filled in. Updating one means replacing its
 * file. BMI Igualas Médicas has one form per type of plan; Saludsa handles the reimbursement online and "Otra" has no
 * known form.
 */
public enum ReimbursementForm {

    CONFIAMED("confiamed.pdf", "confiamed"),
    BMI_IGUALAS_INDIVIDUAL("bmi-igualas-individual.pdf", "bmi-igualas-individual"),
    BMI_IGUALAS_CORPORATE("bmi-igualas-corporate.pdf", "bmi-igualas-corporativo"),
    ECUASANITAS("ecuasanitas.pdf", "ecuasanitas"),
    INMEDICAL("inmedical.pdf", "inmedical");

    public static final String DIRECTORY = "reimbursement-forms/";

    private final String file;
    private final String downloadSlug;

    ReimbursementForm(String file, String downloadSlug) {
        this.file = file;
        this.downloadSlug = downloadSlug;
    }

    /** The classpath location of the file. */
    public String resource() {
        return DIRECTORY + file;
    }

    /** The name the user sees: {@code hoja-reembolso-<insurer>.pdf}, in Spanish. */
    public String fileName() {
        return "hoja-reembolso-" + downloadSlug + ".pdf";
    }

    /** The form of the insurer, or empty without one (no insurer, Saludsa, "Otra"). */
    public static Optional<ReimbursementForm> of(PatientInsurer insurer) {
        if (insurer == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(switch (insurer.insurer()) {
            case CONFIAMED -> CONFIAMED;
            case BMI_IGUALAS -> bmiForm(insurer.planType());
            case ECUASANITAS -> ECUASANITAS;
            case INMEDICAL -> INMEDICAL;
            case SALUDSA, OTHER -> null;
        });
    }

    private static ReimbursementForm bmiForm(HealthPlanType planType) {
        if (planType == null) {
            return null;
        }
        return planType == HealthPlanType.CORPORATE ? BMI_IGUALAS_CORPORATE : BMI_IGUALAS_INDIVIDUAL;
    }

    /** What the record offers for the insurer, or null without one. */
    public static ReimbursementOption optionOf(PatientInsurer insurer) {
        if (insurer == null) {
            return null;
        }
        return switch (insurer.insurer()) {
            case SALUDSA -> ReimbursementOption.ONLINE;
            case OTHER -> ReimbursementOption.FROM_INSURER;
            default -> of(insurer).isPresent() ? ReimbursementOption.PRINTABLE_FORM : null;
        };
    }

}
