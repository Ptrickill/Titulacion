package ec.rehabelite.shared.legal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** MEJ-22 (D161, D162): the legal texts are read with one parser and the four of them are final. */
class LegalDocumentTests {

    private static final List<String> KEYS = List.of("privacy-notice", "consent-data-processing",
            "consent-email-communications", "staff-terms");

    @Test
    void readsTheHeaderAndTheContent() {
        LegalDocument document = LegalDocument.parse("demo", "---\r\nversion: 1.2\r\ntitle: Aviso\r\n---\r\n\r\n"
                + "## Texto\r\n\r\nContenido.\r\n");

        assertThat(document.version()).isEqualTo("1.2");
        assertThat(document.title()).isEqualTo("Aviso");
        assertThat(document.content()).isEqualTo("## Texto\n\nContenido.");
    }

    @Test
    void rejectsAMissingOrAMalformedHeader() {
        assertThatThrownBy(() -> LegalDocument.parse("demo", "## Sin cabecera"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("without header");
        assertThatThrownBy(() -> LegalDocument.parse("demo", "---\nversion: 1.0\ntitle: Aviso\n"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("unterminated");
        assertThatThrownBy(() -> LegalDocument.parse("demo", "---\ntitle: Aviso\n---\nTexto"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> LegalDocument.parse("demo", "---\nversion: " + "1".repeat(31)
                + "\ntitle: Aviso\n---\nTexto")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> LegalDocument.read("does-not-exist")).isInstanceOf(UncheckedIOException.class);
    }

    @ParameterizedTest
    @CsvSource({"privacy-notice, 1.1", "consent-data-processing, 1.1", "consent-email-communications, 1.0",
        "staff-terms, 1.0"})
    void theTextsAreFinal(String key, String version) {
        LegalDocument document = LegalDocument.read(key);
        String text = (document.title() + "\n" + document.content()).toLowerCase(Locale.ROOT);

        // MEJ-24: the notice and the data consent are 1.1; the email consent and the staff terms stay 1.0
        assertThat(document.version()).isEqualTo(version);
        // Adjustment 6 of MEJ-22: no draft, example or placeholder reaches a visible text
        for (String forbidden : List.of("borrador", "ejemplo", "sin validez legal", "[", "]", "todo:")) {
            assertThat(text).as("%s must not contain %s", key, forbidden).doesNotContain(forbidden);
        }
    }

    /** MEJ-24: the consent to process the data cites the version of the notice in force, never an older one. */
    @Test
    void theDataConsentCitesTheCurrentVersionOfTheNotice() {
        String notice = LegalDocument.read("privacy-notice").version();
        String consent = LegalDocument.read("consent-data-processing").content();

        assertThat(consent).contains("el aviso de privacidad, versión " + notice + ".");
        assertThat(consent.split("aviso de privacidad, versión ", -1)).hasSize(2);
    }

    /**
     * MEJ-24 (D181): the notice names each kind of data the AI summary sends (SummaryInput); the table of the PR maps
     * each one to these phrases.
     */
    @Test
    void theNoticeNamesWhatTheAiSummarySends() {
        String notice = LegalDocument.read("privacy-notice").content();

        assertThat(notice).contains("su rango de edad por décadas y su sexo")
                .contains("los factores que lo agravan o lo alivian y el patrón de 24 horas")
                .contains("la tolerancia, la comparación con la sesión anterior y el material usado")
                .contains("la asistencia frente a las sesiones planificadas y si hay una reevaluación pendiente")
                .contains("Nunca le envía su nombre, su identificación, sus fechas, sus datos de contacto, su aseguradora");
    }

    @Test
    void theNoticeNamesTheClinicAndHowToContactIt() {
        String notice = LegalDocument.read("privacy-notice").content();

        assertThat(notice).contains("Juan Diego Monta Salazar").contains("Av. Real Audiencia N58-046")
                .contains("contacto@rehabeliteec.com");
        assertThat(KEYS).allSatisfy(key -> assertThat(LegalDocument.read(key).content()).isNotBlank());
    }

}
