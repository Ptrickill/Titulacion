package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcedureConsentRepository extends JpaRepository<ProcedureConsent, Long> {

    List<ProcedureConsent> findByTreatmentIdOrderByIdAsc(Long treatmentId);

    List<ProcedureConsent> findByTreatmentIdInOrderByIdAsc(Collection<Long> treatmentIds);

    boolean existsByTreatmentIdAndIntervention(Long treatmentId, PlanCatalog.Intervention intervention);

}
