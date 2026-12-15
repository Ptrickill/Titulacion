package ec.rehabelite.patients.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * MEJ-17: the frontend offers exactly the insurers and the plans of the backend, in the same order and with the same
 * labels. It reads {@code frontend/src/app/shared/people/health-insurers.ts}, where each insurer is declared with
 * {@code insurer(...)} and each plan with {@code plan(...)}.
 */
class HealthInsurerCatalogTests {

    private static final Path LIST = Path.of("..", "frontend", "src", "app", "shared", "people", "health-insurers.ts");

    @Test
    void theFrontendOffersEveryInsurerAndPlanOfTheBackend() throws IOException {
        String source = Files.readString(LIST, StandardCharsets.UTF_8);

        assertThat(declared(source, "insurer")).containsExactlyElementsOf(Arrays.stream(HealthInsurer.values())
                .map(insurer -> insurer.name() + "|" + insurer.label()).toList());
        assertThat(declared(source, "plan")).containsExactlyElementsOf(Arrays.stream(HealthPlanType.values())
                .map(plan -> plan.name() + "|" + plan.label()).toList());
    }

    @Test
    void theListHasNoPublicSocialSecurity() {
        assertThat(Arrays.stream(HealthInsurer.values()).map(Enum::name))
                .doesNotContain("IESS", "ISSFA", "ISSPOL")
                .containsExactly("CONFIAMED", "BMI_IGUALAS", "ECUASANITAS", "INMEDICAL", "SALUDSA", "OTHER");
    }

    @Test
    void theLabelOfAnInsurerHasThePlanOfBmiOrTheTextOfOther() {
        assertThat(new PatientInsurer(HealthInsurer.SALUDSA, "ignorado", HealthPlanType.CORPORATE))
                .isEqualTo(new PatientInsurer(HealthInsurer.SALUDSA, null, null))
                .extracting(PatientInsurer::label).isEqualTo("Saludsa");
        assertThat(new PatientInsurer(HealthInsurer.BMI_IGUALAS, null, HealthPlanType.INDIVIDUAL).label())
                .isEqualTo("BMI Igualas Médicas (Individual)");
        PatientInsurer other = new PatientInsurer(HealthInsurer.OTHER, "  Seguros   de Prueba ", null);
        assertThat(other.label()).isEqualTo("Seguros de Prueba");
        assertThat(other.toString()).doesNotContain("Seguros");
        assertThat(new PatientInsurer(HealthInsurer.BMI_IGUALAS, null, null).isComplete()).isFalse();
        assertThat(new PatientInsurer(HealthInsurer.OTHER, " ", null).isComplete()).isFalse();
        assertThat(PatientInsurer.of(null, "x", HealthPlanType.CORPORATE)).isNull();
    }

    private static List<String> declared(String source, String function) {
        List<String> found = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\b" + function + "\\('([A-Z_]+)', '([^']+)'\\)").matcher(source);
        while (matcher.find()) {
            found.add(matcher.group(1) + "|" + matcher.group(2));
        }
        return found;
    }

}
