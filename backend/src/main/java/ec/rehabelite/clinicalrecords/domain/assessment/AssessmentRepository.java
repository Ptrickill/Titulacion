package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    /** The assessment of the kind (the INITIAL one is unique). */
    Optional<Assessment> findByTreatmentIdAndKind(Long treatmentId, ExaminationCatalog.AssessmentKind kind);

    List<Assessment> findByTreatmentIdInAndKind(Collection<Long> treatmentIds, ExaminationCatalog.AssessmentKind kind);

}
