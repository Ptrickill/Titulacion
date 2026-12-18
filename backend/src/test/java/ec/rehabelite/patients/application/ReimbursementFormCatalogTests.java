package ec.rehabelite.patients.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.patients.ReimbursementOption;
import ec.rehabelite.patients.domain.HealthInsurer;
import ec.rehabelite.patients.domain.HealthPlanType;
import ec.rehabelite.patients.domain.PatientInsurer;
import ec.rehabelite.patients.domain.ReimbursementForm;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** MEJ-21: the forms are read at startup (a missing one or a non-PDF stops it) and each insurer finds its own. */
class ReimbursementFormCatalogTests {

    @Test
    void readsEveryFormOfTheClasspathAsAPdfAndReturnsACopy() {
        ReimbursementFormCatalog catalog = new ReimbursementFormCatalog();
        for (ReimbursementForm form : ReimbursementForm.values()) {
            byte[] content = catalog.content(form);
            assertThat(new String(content, 0, 5, StandardCharsets.US_ASCII)).as(form.name()).isEqualTo("%PDF-");
            content[0] = 0;
            assertThat(catalog.content(form)[0]).isEqualTo((byte) '%');
        }
    }

    @Test
    void aMissingFileOrOneThatIsNotAPdfStopsTheApplication() {
        assertThatThrownBy(() -> ReimbursementFormCatalog.load(location -> {
            throw new UncheckedIOException("Missing reimbursement form " + location, new java.io.IOException());
        })).isInstanceOf(UncheckedIOException.class).hasMessageContaining("reimbursement-forms/confiamed.pdf");

        assertThatThrownBy(() -> ReimbursementFormCatalog.load(
                location -> "<html></html>".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("is not a PDF");
        assertThatThrownBy(() -> ReimbursementFormCatalog.load(location -> new byte[0]))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void twoPrintableFormsAreEqualWhenTheirNameAndTheirBytesAre() {
        var form = new ReimbursementFormService.PrintableForm("hoja-reembolso-confiamed.pdf", new byte[] {1, 2});
        var same = new ReimbursementFormService.PrintableForm("hoja-reembolso-confiamed.pdf", new byte[] {1, 2});
        var other = new ReimbursementFormService.PrintableForm("hoja-reembolso-confiamed.pdf", new byte[] {1, 3});

        assertThat(form).isEqualTo(same).hasSameHashCodeAs(same).isNotEqualTo(other);
        assertThat(form.toString()).isEqualTo("PrintableForm[hoja-reembolso-confiamed.pdf]");
    }

    @Test
    void eachInsurerHasItsFormAndItsOption() {
        assertThat(formOf(HealthInsurer.CONFIAMED, null)).contains(ReimbursementForm.CONFIAMED);
        assertThat(formOf(HealthInsurer.BMI_IGUALAS, HealthPlanType.INDIVIDUAL))
                .contains(ReimbursementForm.BMI_IGUALAS_INDIVIDUAL);
        assertThat(formOf(HealthInsurer.BMI_IGUALAS, HealthPlanType.CORPORATE))
                .contains(ReimbursementForm.BMI_IGUALAS_CORPORATE);
        assertThat(formOf(HealthInsurer.ECUASANITAS, null)).contains(ReimbursementForm.ECUASANITAS);
        assertThat(formOf(HealthInsurer.INMEDICAL, null)).contains(ReimbursementForm.INMEDICAL);
        assertThat(formOf(HealthInsurer.SALUDSA, null)).isEmpty();
        assertThat(formOf(HealthInsurer.OTHER, null)).isEmpty();
        assertThat(formOf(HealthInsurer.BMI_IGUALAS, null)).isEmpty();
        assertThat(ReimbursementForm.of(null)).isEmpty();

        assertThat(ReimbursementForm.optionOf(new PatientInsurer(HealthInsurer.CONFIAMED, null, null)))
                .isEqualTo(ReimbursementOption.PRINTABLE_FORM);
        assertThat(ReimbursementForm.optionOf(new PatientInsurer(HealthInsurer.SALUDSA, null, null)))
                .isEqualTo(ReimbursementOption.ONLINE);
        assertThat(ReimbursementForm.optionOf(new PatientInsurer(HealthInsurer.OTHER, "Aseguradora de Prueba", null)))
                .isEqualTo(ReimbursementOption.FROM_INSURER);
        assertThat(ReimbursementForm.optionOf(new PatientInsurer(HealthInsurer.BMI_IGUALAS, null, null))).isNull();
        assertThat(ReimbursementForm.optionOf(null)).isNull();

        assertThat(ReimbursementForm.BMI_IGUALAS_CORPORATE.fileName())
                .isEqualTo("hoja-reembolso-bmi-igualas-corporativo.pdf");
        assertThat(ReimbursementForm.BMI_IGUALAS_CORPORATE.resource())
                .isEqualTo("reimbursement-forms/bmi-igualas-corporate.pdf");
    }

    private static Optional<ReimbursementForm> formOf(HealthInsurer insurer, HealthPlanType planType) {
        return ReimbursementForm.of(new PatientInsurer(insurer, null, planType));
    }

}
