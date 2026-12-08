package ec.rehabelite.aisummary.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiSummaryRepository extends JpaRepository<AiSummary, Long> {

    /** The summaries of the treatment except the discarded ones (HU-17, D109), the most recent first. */
    List<AiSummary> findByTreatmentIdAndStatusNotOrderByGeneratedAtDescIdDesc(Long treatmentId,
            AiSummaryStatus status);

    boolean existsByTreatmentIdAndStatus(Long treatmentId, AiSummaryStatus status);

}
