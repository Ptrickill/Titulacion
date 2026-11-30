package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TreatmentAnamnesisRepository extends JpaRepository<TreatmentAnamnesis, Long> {

    Optional<TreatmentAnamnesis> findByTreatmentId(Long treatmentId);

    List<TreatmentAnamnesis> findByTreatmentIdIn(Collection<Long> treatmentIds);

}
