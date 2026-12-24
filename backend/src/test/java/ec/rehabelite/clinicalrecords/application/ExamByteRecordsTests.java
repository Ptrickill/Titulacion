package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.clinicalrecords.application.ExamFileProcessor.Frame;
import ec.rehabelite.clinicalrecords.application.ExamFileProcessor.ProcessedFile;
import ec.rehabelite.clinicalrecords.application.ExamFileProcessor.StrippedJpeg;
import ec.rehabelite.clinicalrecords.application.ExamService.FileContent;
import org.junit.jupiter.api.Test;

/** TEC-19 (Sonar S6218): the records that carry the bytes of an exam file compare them by content. */
class ExamByteRecordsTests {

    private static final byte[] BYTES = {1, 2, 3};

    @Test
    void aProcessedFileIsEqualToAnotherWithTheSameBytesAndNeverPrintsThem() {
        ProcessedFile file = new ProcessedFile("image/png", "png", BYTES.clone(), 1);

        assertThat(file).isEqualTo(new ProcessedFile("image/png", "png", BYTES.clone(), 1))
                .hasSameHashCodeAs(new ProcessedFile("image/png", "png", BYTES.clone(), 1))
                .isNotEqualTo(new ProcessedFile("image/png", "png", new byte[] {1, 2, 4}, 1))
                .isNotEqualTo(new ProcessedFile("image/png", "png", BYTES.clone(), 6))
                .isNotEqualTo(new ProcessedFile("image/jpeg", "jpg", BYTES.clone(), 1))
                .isNotEqualTo(new ProcessedFile("image/png", "jpg", BYTES.clone(), 1))
                .isNotEqualTo("image/png");
        assertThat(file).hasToString("ProcessedFile[image/png, 3 bytes]");
    }

    @Test
    void aStrippedJpegIsEqualToAnotherWithTheSameBytesAndNeverPrintsThem() {
        StrippedJpeg jpeg = new StrippedJpeg(BYTES.clone(), 6);

        assertThat(jpeg).isEqualTo(new StrippedJpeg(BYTES.clone(), 6))
                .hasSameHashCodeAs(new StrippedJpeg(BYTES.clone(), 6))
                .isNotEqualTo(new StrippedJpeg(new byte[] {9}, 6))
                .isNotEqualTo(new StrippedJpeg(BYTES.clone(), 1))
                .isNotEqualTo(BYTES);
        assertThat(jpeg).hasToString("StrippedJpeg[3 bytes, orientation 6]");
    }

    @Test
    void aJpegFrameIsEqualToAnotherWithTheSameSamplingFactors() {
        Frame frame = new Frame(4000, 3000, true, new int[] {2, 1, 1}, new int[] {2, 1, 1});

        assertThat(frame).isEqualTo(new Frame(4000, 3000, true, new int[] {2, 1, 1}, new int[] {2, 1, 1}))
                .hasSameHashCodeAs(new Frame(4000, 3000, true, new int[] {2, 1, 1}, new int[] {2, 1, 1}))
                .isNotEqualTo(new Frame(4000, 3000, true, new int[] {1, 1, 1}, new int[] {2, 1, 1}))
                .isNotEqualTo(new Frame(4000, 3000, true, new int[] {2, 1, 1}, new int[] {1, 1, 1}))
                .isNotEqualTo(new Frame(4000, 3000, false, new int[] {2, 1, 1}, new int[] {2, 1, 1}))
                .isNotEqualTo(new Frame(4001, 3000, true, new int[] {2, 1, 1}, new int[] {2, 1, 1}))
                .isNotEqualTo(new Frame(4000, 3001, true, new int[] {2, 1, 1}, new int[] {2, 1, 1}))
                .isNotEqualTo("frame");
        assertThat(frame).hasToString("Frame[4000x3000, progressive true, [2, 1, 1]x[2, 1, 1]]");
        assertThat(frame.coefficientBytes()).isEqualTo(36_096_000L);
    }

    @Test
    void aFileContentIsEqualToAnotherWithTheSameBytesAndNeverPrintsThem() {
        FileContent content = new FileContent(BYTES.clone(), "application/pdf", "examen-1-1.pdf");

        assertThat(content).isEqualTo(new FileContent(BYTES.clone(), "application/pdf", "examen-1-1.pdf"))
                .hasSameHashCodeAs(new FileContent(BYTES.clone(), "application/pdf", "examen-1-1.pdf"))
                .isNotEqualTo(new FileContent(new byte[] {7}, "application/pdf", "examen-1-1.pdf"))
                .isNotEqualTo(new FileContent(BYTES.clone(), "image/png", "examen-1-1.pdf"))
                .isNotEqualTo(new FileContent(BYTES.clone(), "application/pdf", "examen-1-2.pdf"))
                .isNotEqualTo(null);
        assertThat(content).hasToString("FileContent[application/pdf]");
    }

}
