package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TreatmentPlanRepository extends JpaRepository<TreatmentPlan, Long> {

    Optional<TreatmentPlan> findByTreatmentId(Long treatmentId);

    List<TreatmentPlan> findByTreatmentIdIn(Collection<Long> treatmentIds);

    /**
     * MEJ-12: the interventions planned for the patient's open treatment (active or in assessment), in one statement;
     * empty without a plan.
     */
    @Query("""
            SELECT i.intervention FROM PlanIntervention i JOIN i.plan p
            JOIN Treatment t ON t.id = p.treatmentId JOIN t.clinicalRecord r
            WHERE r.patientId = :patientId
              AND t.status IN (ec.rehabelite.clinicalrecords.domain.TreatmentStatus.ACTIVE,
                               ec.rehabelite.clinicalrecords.domain.TreatmentStatus.IN_ASSESSMENT)""")
    List<Intervention> findPlannedInterventionsOfOpenTreatment(@Param("patientId") Long patientId);

}
