package ec.rehabelite.reports.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.reports.application.ReportService.ReportFile;
import org.junit.jupiter.api.Test;

/** TEC-19 (Sonar S6218): the PDF of the report is compared by its bytes and never printed. */
class ReportFileTests {

    @Test
    void aReportFileIsEqualToAnotherWithTheSameBytesAndNeverPrintsThem() {
        ReportFile file = new ReportFile("informe-operativo-2026-12-21.pdf", new byte[] {1, 2, 3});

        assertThat(file).isEqualTo(new ReportFile("informe-operativo-2026-12-21.pdf", new byte[] {1, 2, 3}))
                .hasSameHashCodeAs(new ReportFile("informe-operativo-2026-12-21.pdf", new byte[] {1, 2, 3}))
                .isNotEqualTo(new ReportFile("informe-operativo-2026-12-21.pdf", new byte[] {1, 2}))
                .isNotEqualTo(new ReportFile("informe-operativo-2026-12-20.pdf", new byte[] {1, 2, 3}))
                .isNotEqualTo("informe-operativo-2026-12-21.pdf");
        assertThat(file).hasToString("ReportFile[informe-operativo-2026-12-21.pdf, 3 bytes]");
    }

}
