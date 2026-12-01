package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    /** The assessment of the kind (the INITIAL one is unique). */
    Optional<Assessment> findByTreatmentIdAndKind(Long treatmentId, ExaminationCatalog.AssessmentKind kind);

    List<Assessment> findByTreatmentIdInAndKind(Collection<Long> treatmentIds, ExaminationCatalog.AssessmentKind kind);

    /** The most recent assessment of the treatment, of any kind (MEJ-10: the start of the next reassessment). */
    Optional<Assessment> findFirstByTreatmentIdOrderByAssessedOnDescIdDesc(Long treatmentId);

    /** Every assessment of the treatment in chronological order (MEJ-10: the comparison). */
    List<Assessment> findByTreatmentIdOrderByAssessedOnAscIdAsc(Long treatmentId);

    /** Every assessment of the treatments, without their children (MEJ-10: the reassessments due of "Inicio"). */
    List<Assessment> findByTreatmentIdIn(Collection<Long> treatmentIds);

    /** The assessment of the kind with the zones of its pain map, in one statement (MEJ-09). */
    @Query("""
            SELECT a FROM Assessment a LEFT JOIN FETCH a.painZones
            WHERE a.treatmentId = :treatmentId AND a.kind = :kind""")
    Optional<Assessment> findWithPainZones(Long treatmentId, ExaminationCatalog.AssessmentKind kind);

}
