package ec.rehabelite.clinicalrecords.domain.assessment;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClinicalBackgroundRepository extends JpaRepository<ClinicalBackground, Long> {

    Optional<ClinicalBackground> findByClinicalRecordId(Long clinicalRecordId);

}
