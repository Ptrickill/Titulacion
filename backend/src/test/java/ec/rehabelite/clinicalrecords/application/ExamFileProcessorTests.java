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
import java.time.Duration;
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

    private final ExamFileProcessor processor = new ExamFileProcessor(properties(), new ImageDecodingGate(properties()));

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

    // ---------------------------------------------------------------- TEC-20: memory

    private static final int MAX_SIDE = 2000;
    private static final long MAX_READ_PIXELS = 16_000_000L;
    private static final long MAX_READ_BYTES = 48_000_000L;

    @Test
    void theReadImageNeverPassesSixteenMegapixelsNorFortyEightMegabytesAndKeepsTheFullSideUpToThreeBytesAPixel() {
        int[] bytesPerPixel = {1, 2, 3, 4, 6, 8};
        for (int width = 1; width <= 12_000; width += 97) {
            for (int height = 1; height <= 12_000; height += 89) {
                if ((long) width * height > ExamFileProcessor.MAX_PIXELS) {
                    continue;
                }
                for (int bpp : bytesPerPixel) {
                    int step = ExamFileProcessor.readStep(width, height, bpp, MAX_SIDE);
                    long readWidth = ExamFileProcessor.ceilDiv(width, step);
                    long readHeight = ExamFileProcessor.ceilDiv(height, step);
                    String image = width + "x" + height + " at " + bpp + " B/px, step " + step;
                    // Rule 1: never more than 16 MP nor 48 MB read
                    assertThat(readWidth * readHeight).as(image).isLessThanOrEqualTo(MAX_READ_PIXELS);
                    assertThat(readWidth * readHeight * bpp).as(image).isLessThanOrEqualTo(MAX_READ_BYTES);
                    // Rule 2: up to 3 bytes per pixel, the side read is never below the final size
                    if (bpp <= 3) {
                        assertThat(Math.max(readWidth, readHeight)).as(image)
                                .isGreaterThanOrEqualTo(Math.min(MAX_SIDE, Math.max(width, height)));
                    }
                    // And it is the smallest step that fits: one less does not
                    if (step > 1) {
                        long w = ExamFileProcessor.ceilDiv(width, step - 1);
                        long h = ExamFileProcessor.ceilDiv(height, step - 1);
                        assertThat(w * h > MAX_READ_PIXELS || w * h * bpp > MAX_READ_BYTES).as(image).isTrue();
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
        // width, height, bytes per pixel, step: 16 MP of RGB (48 MB) are read whole, one more column halves them
        "4000, 4000, 3, 1", "4001, 4000, 3, 2", "6000, 6000, 3, 2", "10000, 8000, 3, 3", "8944, 8944, 1, 3",
        "2000, 2000, 8, 1",
        // RGBA and 16-bit RGBA: 48 MB decide before 16 MP, and the side read may be below 2000 px
        "3464, 3464, 4, 1", "3465, 3465, 4, 2", "4000, 4000, 4, 2", "3800, 3800, 4, 2",
        "2449, 2449, 8, 1", "2450, 2450, 8, 2", "3000, 3000, 8, 2"})
    void theStepChangesExactlyAtTheLimits(int width, int height, int bytesPerPixel, int step) {
        assertThat(ExamFileProcessor.readStep(width, height, bytesPerPixel, MAX_SIDE)).isEqualTo(step);
    }

    @Test
    void aLargeJpegReadAtAFractionKeepsTheFinalSizeAndItsOrientation() throws IOException {
        // 17 MP: read one of every two pixels (2500 x 1700), then reduced to 2000 px and rotated
        ProcessedFile file = processor.process("columna.jpg", TestExamFiles.jpegWithMetadata(5000, 3400, 6));

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.content()));
        assertThat(file.exifOrientation()).isEqualTo(1);
        assertThat(image.getWidth()).isEqualTo(1360);
        assertThat(image.getHeight()).isEqualTo(2000);
        assertThat(new Color(image.getRGB(1300, 100)).getRed()).isGreaterThan(200);
        assertThat(TestExamFiles.contains(file.content(), TestExamFiles.SECRET)).isFalse();
    }

    @Test
    void aLargePngIsReadAtAFractionAndKeepsTheFinalSize() throws IOException {
        // 36 MP of RGB (108 MB decoded whole): read at step 2 (3000 x 3000, 27 MB)
        ProcessedFile file = processor.process("torax.png", TestExamFiles.blankPng(6000, 6000, 8, 2));

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.content()));
        assertThat(image.getWidth()).isEqualTo(2000);
        assertThat(image.getHeight()).isEqualTo(2000);
    }

    @Test
    void anRgbaPngOfUpToFortyEightMegabytesIsReadWholeAndALargerOneMayEndBelowTheMaximumSide() throws IOException {
        // 8-bit RGBA, 3464 x 3464 (48 MB): read whole, reduced to 2000 px
        ProcessedFile rgba = processor.process("mano.png", TestExamFiles.blankPng(3464, 3464, 8, 6));
        BufferedImage reduced = ImageIO.read(new ByteArrayInputStream(rgba.content()));
        assertThat(reduced.getWidth()).isEqualTo(2000);
        assertThat(reduced.getColorModel().hasAlpha()).isTrue();

        // 8-bit RGBA, 3800 x 3800 (58 MB): the memory wins, read at step 2 and kept at 1900 px (the exception)
        ProcessedFile large = processor.process("mano.png", TestExamFiles.blankPng(3800, 3800, 8, 6));
        assertThat(ImageIO.read(new ByteArrayInputStream(large.content())).getWidth()).isEqualTo(1900);

        // 16-bit RGBA, 3000 x 3000 (72 MB): read at step 2 and kept at 1500 px (the exception)
        ProcessedFile deep = processor.process("mano.png", TestExamFiles.blankPng(3000, 3000, 16, 6));
        BufferedImage kept = ImageIO.read(new ByteArrayInputStream(deep.content()));
        assertThat(kept.getWidth()).isEqualTo(1500);
        assertThat(kept.getHeight()).isEqualTo(1500);
    }

    @Test
    void theCoefficientsAreCountedOnlyForAJpegWithSeveralScans() {
        byte[] progressive = TestExamFiles.progressiveJpeg(64, 48);
        byte[] sequentialMultiScan = TestExamFiles.multiScanSequentialJpeg(64, 48);

        assertThat(ExamFileProcessor.bufferedCoefficientBytes(TestExamFiles.image(64, 48, "jpg"))).isZero();
        // 12 MP color 4:2:0: Y 500 x 376 blocks (rounded up to its factor 2), Cb and Cr 250 x 188, 128 bytes each
        assertThat(ExamFileProcessor.bufferedCoefficientBytes(TestExamFiles.withFrameSize(progressive, 4000, 3000)))
                .isEqualTo(36_096_000L).isLessThan(ExamFileProcessor.MAX_JPEG_COEFFICIENT_BYTES);
        // Sequential (SOF0) but with a scan per component, 4:4:4: three components of 500 x 375 blocks
        assertThat(ExamFileProcessor.bufferedCoefficientBytes(
                TestExamFiles.withFrameSize(sequentialMultiScan, 4000, 3000))).isEqualTo(72_000_000L);
    }

    @Test
    void aJpegWithSeveralScansIsAcceptedUpToTheLimitAndRefusedAboveIt() throws IOException {
        byte[] progressive = TestExamFiles.progressiveJpeg(1200, 800);
        byte[] sequentialMultiScan = TestExamFiles.multiScanSequentialJpeg(640, 480);

        assertThat(processor.process("rodilla.jpg", progressive).content()).isEqualTo(progressive);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(
                processor.process("rodilla.jpg", sequentialMultiScan).content()));
        assertThat(decoded.getWidth()).isEqualTo(640);

        // 35 MP progressive 4:2:0 (105 MB of coefficients) and 12 MP sequential with a scan per component 4:4:4 (72 MB),
        // both above the 40 MiB that fit
        assertThatThrownBy(() -> processor.process("rodilla.jpg",
                TestExamFiles.withFrameSize(TestExamFiles.progressiveJpeg(64, 48), 7000, 5000)))
                .isInstanceOf(BusinessRuleException.class).hasMessage(ExamFileProcessor.MULTI_SCAN_JPEG_TOO_LARGE);
        assertThatThrownBy(() -> processor.process("rodilla.jpg",
                TestExamFiles.withFrameSize(sequentialMultiScan, 4000, 3000)))
                .isInstanceOf(BusinessRuleException.class).hasMessage(ExamFileProcessor.MULTI_SCAN_JPEG_TOO_LARGE);
        // A baseline JPEG of the same size keeps no coefficients: it is read at a fraction like any other image
        assertThat(ExamFileProcessor.bufferedCoefficientBytes(
                TestExamFiles.withFrameSize(TestExamFiles.image(64, 48, "jpg"), 7000, 5000))).isZero();
    }

    private static AppProperties properties() {
        AppProperties properties = Mockito.mock(AppProperties.class);
        Mockito.when(properties.exams()).thenReturn(new AppProperties.Exams(DataSize.ofMegabytes(8), 2000, 0.85f,
                DataSize.ofMegabytes(800), 80, Duration.ofMinutes(2)));
        return properties;
    }

}
