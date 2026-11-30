package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TreatmentPlanRepository extends JpaRepository<TreatmentPlan, Long> {

    Optional<TreatmentPlan> findByTreatmentId(Long treatmentId);

    List<TreatmentPlan> findByTreatmentIdIn(Collection<Long> treatmentIds);

}
