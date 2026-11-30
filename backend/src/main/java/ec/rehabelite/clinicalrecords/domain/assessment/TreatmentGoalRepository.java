package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TreatmentGoalRepository extends JpaRepository<TreatmentGoal, Long> {

    List<TreatmentGoal> findByTreatmentIdOrderByIdAsc(Long treatmentId);

    List<TreatmentGoal> findByTreatmentIdInOrderByIdAsc(Collection<Long> treatmentIds);

}
