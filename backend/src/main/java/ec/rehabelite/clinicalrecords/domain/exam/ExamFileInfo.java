package ec.rehabelite.clinicalrecords.domain.exam;

import java.time.Instant;

/** A file of an exam without its bytes (MEJ-11), read with a JPQL constructor expression. */
public record ExamFileInfo(Long id, Long examId, String originalName, String contentType, long sizeBytes,
        short exifOrientation, Instant createdAt) {

    /** Never print the original name, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "ExamFileInfo[id=" + id + ", examId=" + examId + "]";
    }

}
