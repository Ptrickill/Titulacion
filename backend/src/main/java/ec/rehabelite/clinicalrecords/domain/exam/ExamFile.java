package ec.rehabelite.clinicalrecords.domain.exam;

import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A file of an exam (MEJ-11): the original name (encrypted, it may carry personal data), the type, the size, the EXIF
 * orientation of a JPEG kept as is, and the bytes, already encrypted with {@code ClinicalDataCipher.encryptBytes}.
 * Never changes nor is deleted, so it has no versions. Listing the files never reads their bytes
 * ({@link ExamFileRepository#findInfoByExamIds}).
 */
@Entity
@Table(name = "exam_files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExamFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_id", nullable = false, updatable = false)
    private Long examId;

    @Convert(converter = EncryptedText.class)
    @Column(name = "original_name", nullable = false, updatable = false)
    private String originalName;

    @Column(name = "content_type", nullable = false, updatable = false, length = 20)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "exif_orientation", nullable = false, updatable = false)
    private short exifOrientation;

    /** The encrypted bytes. */
    @Column(nullable = false, updatable = false)
    private byte[] content;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static ExamFile of(Long examId, String originalName, String contentType, long sizeBytes,
            int exifOrientation, byte[] encryptedContent, Long userId, Instant now) {
        ExamFile file = new ExamFile();
        file.examId = examId;
        file.originalName = originalName;
        file.contentType = contentType;
        file.sizeBytes = sizeBytes;
        file.exifOrientation = (short) exifOrientation;
        file.content = encryptedContent;
        file.createdBy = userId;
        file.createdAt = now;
        return file;
    }

}
