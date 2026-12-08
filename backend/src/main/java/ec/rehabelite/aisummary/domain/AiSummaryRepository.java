package ec.rehabelite.aisummary.domain;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiSummaryRepository extends JpaRepository<AiSummary, Long> {

    /** The summaries of the treatment except the discarded ones (HU-17, D109), the most recent first. */
    List<AiSummary> findByTreatmentIdAndStatusNotOrderByGeneratedAtDescIdDesc(Long treatmentId,
            AiSummaryStatus status);

    boolean existsByTreatmentIdAndStatus(Long treatmentId, AiSummaryStatus status);

    /**
     * The summary, locking its row until the transaction ends (HU-17): an approval and a discard of the same summary
     * at the same time run one after the other, and the second one finds it already reviewed.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AiSummary s WHERE s.id = :id")
    Optional<AiSummary> findForUpdate(@Param("id") Long id);

    /** The approved summaries of the treatments (HU-17, D110: the clinical export), the oldest approval first. */
    List<AiSummary> findByTreatmentIdInAndStatusOrderByReviewedAtAscIdAsc(Collection<Long> treatmentIds,
            AiSummaryStatus status);

}
