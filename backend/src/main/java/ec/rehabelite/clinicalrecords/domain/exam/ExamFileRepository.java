package ec.rehabelite.clinicalrecords.domain.exam;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamFileRepository extends JpaRepository<ExamFile, Long> {

    /** The file with its (encrypted) bytes, only if it belongs to the exam. */
    Optional<ExamFile> findByIdAndExamId(Long id, Long examId);

    long countByExamId(Long examId);

    /** The files of the exams without their bytes, in the order they were added; one statement. */
    @Query("""
            SELECT new ec.rehabelite.clinicalrecords.domain.exam.ExamFileInfo(f.id, f.examId, f.originalName,
                   f.contentType, f.sizeBytes, f.exifOrientation, f.createdAt)
            FROM ExamFile f WHERE f.examId IN :examIds ORDER BY f.id""")
    List<ExamFileInfo> findInfoByExamIds(@Param("examIds") Collection<Long> examIds);

    /** The position of the file among the files of its exam (1 for the first), for its download name. */
    @Query("SELECT COUNT(f) FROM ExamFile f WHERE f.examId = :examId AND f.id <= :fileId")
    long positionInExam(@Param("examId") Long examId, @Param("fileId") Long fileId);

    /** Number of files of every exam, for the storage indicator. */
    @Query("SELECT COUNT(f) FROM ExamFile f")
    long countFiles();

    /** Space the files take in the database, with their indexes and TOAST storage, in bytes. */
    @Query(nativeQuery = true, value = "SELECT pg_total_relation_size('exam_files')")
    long storageBytes();

}
