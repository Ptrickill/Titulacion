package ec.rehabelite.clinicalrecords.domain.exam;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/**
 * A complementary exam of a clinical record (MEJ-11): type, day, treatment (optional), body zone (optional) and short
 * findings, encrypted. Its files are {@link ExamFile}. Never deleted (rule 4); every version is kept by Envers.
 */
@Entity
@Table(name = "exams")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Exam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "clinical_record_id", nullable = false, updatable = false)
    private Long clinicalRecordId;

    @Column(name = "treatment_id")
    private Long treatmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "exam_type", nullable = false, length = 20)
    private ExamType type;

    @Column(name = "exam_date", nullable = false)
    private LocalDate examDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "zone_code", length = 40)
    private BodyZone zone;

    @Convert(converter = EncryptedText.class)
    private String findings;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public static Exam create(Long clinicalRecordId, ExamData data, Long userId, Instant now) {
        Exam exam = new Exam();
        exam.clinicalRecordId = clinicalRecordId;
        exam.apply(data);
        exam.createdBy = userId;
        exam.createdAt = now;
        return exam;
    }

    /**
     * Replaces the data of the exam.
     *
     * @return whether anything changed
     */
    public boolean update(ExamData data, Long userId, Instant now) {
        if (data.equals(data())) {
            return false;
        }
        apply(data);
        updatedBy = userId;
        updatedAt = now;
        return true;
    }

    public ExamData data() {
        return new ExamData(type, examDate, treatmentId, zone, findings);
    }

    private void apply(ExamData data) {
        type = Objects.requireNonNull(data.type());
        examDate = Objects.requireNonNull(data.examDate());
        treatmentId = data.treatmentId();
        zone = data.zone();
        findings = data.findings();
    }

}
