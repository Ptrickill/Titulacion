package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.TestExamFiles;
import ec.rehabelite.clinicalrecords.application.ExamFileProcessor.ProcessedFile;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.util.unit.DataSize;

/** MEJ-11: the type, the metadata and the size of the exam files, without a database. */
class ExamFileProcessorTests {

    private final ExamFileProcessor processor = new ExamFileProcessor(properties());

    @Test
    void aJpegLosesItsMetadataWithoutBeingRecompressedAndKeepsItsOrientationApart() {
        byte[] original = TestExamFiles.jpegWithMetadata(120, 80, 6);
        byte[] plain = TestExamFiles.image(120, 80, "jpg");

        ProcessedFile file = processor.process("rodilla.JPG", original);

        assertThat(file.contentType()).isEqualTo("image/jpeg");
        assertThat(file.extension()).isEqualTo("jpg");
        assertThat(file.exifOrientation()).isEqualTo(6);
        assertThat(TestExamFiles.contains(file.content(), TestExamFiles.SECRET)).isFalse();
        assertThat(TestExamFiles.hasJpegMetadata(file.content())).isFalse();
        // The same bytes as the JPEG without the added segments: nothing was decoded and written again
        assertThat(file.content()).isEqualTo(plain);
    }

    @Test
    void aLargeJpegIsReducedWithItsOrientationApplied() throws IOException {
        ProcessedFile file = processor.process("columna.jpeg", TestExamFiles.jpegWithMetadata(3000, 1000, 6));

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.content()));
        assertThat(file.exifOrientation()).isEqualTo(1);
        assertThat(image.getWidth()).isEqualTo(667);
        assertThat(image.getHeight()).isEqualTo(2000);
        assertThat(TestExamFiles.hasJpegMetadata(file.content())).isFalse();
        assertThat(TestExamFiles.contains(file.content(), TestExamFiles.SECRET)).isFalse();
        // Rotated 90° clockwise: the red top-left quarter is now at the top right
        assertThat(new Color(image.getRGB(600, 100)).getRed()).isGreaterThan(200);
        assertThat(new Color(image.getRGB(60, 100)).getGreen()).isGreaterThan(200);
    }

    @Test
    void aPngLosesItsTextAndTimeChunksAndALargeOneIsReduced() throws IOException {
        ProcessedFile small = processor.process("mano.png", TestExamFiles.pngWithMetadata(100, 60));
        assertThat(small.contentType()).isEqualTo("image/png");
        assertThat(TestExamFiles.contains(small.content(), TestExamFiles.SECRET)).isFalse();
        assertThat(TestExamFiles.contains(small.content(), "tIME")).isFalse();
        assertThat(small.content()).isEqualTo(TestExamFiles.image(100, 60, "png"));

        ProcessedFile large = processor.process("mano.png", TestExamFiles.pngWithMetadata(2600, 1300));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(large.content()));
        assertThat(image.getWidth()).isEqualTo(2000);
        assertThat(image.getHeight()).isEqualTo(1000);
        assertThat(TestExamFiles.contains(large.content(), TestExamFiles.SECRET)).isFalse();
    }

    @Test
    void aPdfLosesItsDocumentInformationAndItsXmp() throws IOException {
        ProcessedFile file = processor.process("informe.pdf", TestExamFiles.pdfWithMetadata());

        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(TestExamFiles.contains(file.content(), TestExamFiles.SECRET)).isFalse();
        try (PDDocument document = Loader.loadPDF(file.content())) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            assertThat(document.getDocumentCatalog().getMetadata()).isNull();
            assertThat(document.getDocumentInformation().getAuthor()).isNull();
        }
    }

    @Test
    void anEncryptedPdfIsRefused() {
        assertThatThrownBy(() -> processor.process("informe.pdf", TestExamFiles.encryptedPdf()))
                .isInstanceOf(BusinessRuleException.class).hasMessage(ExamFileProcessor.ENCRYPTED_PDF);
    }

    @ParameterizedTest
    @CsvSource({"informe.pdf, %PDF-1.7 not really a document, El PDF está dañado o no se puede leer.",
            "notas.pdf, plain text pretending to be a PDF, 'Solo se admiten archivos PDF, JPG o PNG.'",
            "foto.gif, GIF89a, 'Solo se admiten archivos PDF, JPG o PNG.'"})
    void aFileThatIsNotWhatItSaysIsRefused(String name, String content, String message) {
        assertThatThrownBy(() -> processor.process(name, content.getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(BusinessRuleException.class).hasMessage(message);
    }

    @ParameterizedTest
    @CsvSource({"foto.jpg, png", "foto.png, jpg", "foto, png", "foto.pdf, jpg"})
    void theExtensionMustMatchTheContent(String name, String format) {
        assertThatThrownBy(() -> processor.process(name, TestExamFiles.image(20, 20, format)))
                .isInstanceOf(BusinessRuleException.class).hasMessage(ExamFileProcessor.EXTENSION_MISMATCH);
    }

    @Test
    void aBrokenImageOrAnEmptyFileIsRefused() {
        byte[] truncated = java.util.Arrays.copyOf(TestExamFiles.image(50, 50, "png"), 40);
        assertThatThrownBy(() -> processor.process("mano.png", truncated))
                .isInstanceOf(BusinessRuleException.class).hasMessage(ExamFileProcessor.UNREADABLE_IMAGE);
        assertThatThrownBy(() -> processor.process("mano.png", new byte[0]))
                .isInstanceOf(InvalidRequestException.class);
    }

    @ParameterizedTest
    @CsvSource({"1, 0, 0", "2, 2, 0", "3, 2, 1", "4, 0, 1", "5, 0, 0", "6, 1, 0", "7, 1, 2", "8, 0, 2"})
    void eachOrientationPutsTheTopLeftPixelInItsPlace(int orientation, int x, int y) {
        // A 3x2 image whose top-left pixel is white
        BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFFFFFF);

        BufferedImage oriented = ExamFileProcessor.oriented(image, orientation);

        assertThat(oriented.getWidth()).isEqualTo(orientation >= 5 ? 2 : 3);
        assertThat(oriented.getRGB(x, y) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    }

    @Test
    void aMalformedExifSegmentMeansNoOrientation() {
        byte[] segment = "Exif\0\0MM\0*\0\0\0ÿ".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(ExamFileProcessor.exifOrientation(segment, 0, segment.length)).isEqualTo(1);
    }

    private static AppProperties properties() {
        AppProperties properties = Mockito.mock(AppProperties.class);
        Mockito.when(properties.exams()).thenReturn(new AppProperties.Exams(DataSize.ofMegabytes(8), 2000, 0.85f,
                DataSize.ofMegabytes(800), 80));
        return properties;
    }

}
