package ec.rehabelite.clinicalrecords.domain.exam;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamRepository extends JpaRepository<Exam, Long> {

    /** The exams of a clinical record, the most recent first. */
    List<Exam> findByClinicalRecordIdOrderByExamDateDescIdDesc(Long clinicalRecordId);

    /** The exam locked until the transaction ends: two uploads to the same exam count its files one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Exam e WHERE e.id = :id")
    Optional<Exam> findForUpdate(@Param("id") Long id);

}
