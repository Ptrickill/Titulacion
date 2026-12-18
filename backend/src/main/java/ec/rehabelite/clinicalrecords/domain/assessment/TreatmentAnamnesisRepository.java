package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TreatmentAnamnesisRepository extends JpaRepository<TreatmentAnamnesis, Long> {

    Optional<TreatmentAnamnesis> findByTreatmentId(Long treatmentId);

    List<TreatmentAnamnesis> findByTreatmentIdIn(Collection<Long> treatmentIds);

    /** The anamneses of the treatments with their flags, in one statement (MEJ-10: the red flags of "Inicio"). */
    @Query("""
            SELECT DISTINCT a FROM TreatmentAnamnesis a LEFT JOIN FETCH a.flags
            WHERE a.treatmentId IN :treatmentIds""")
    List<TreatmentAnamnesis> findWithFlags(Collection<Long> treatmentIds);

}
