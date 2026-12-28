package ec.rehabelite.aisummary.application;

import ec.rehabelite.aisummary.domain.AiSummary;
import ec.rehabelite.aisummary.domain.AiSummaryRepository;
import ec.rehabelite.aisummary.domain.AiSummaryStatus;
import ec.rehabelite.sessions.ApprovedSummaries;
import ec.rehabelite.sessions.ApprovedSummary;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** HU-17 (D110): the approved AI summaries, for the export of the clinical record. */
@Service
@RequiredArgsConstructor
class ApprovedSummariesService implements ApprovedSummaries {

    private final AiSummaryRepository repository;
    private final JsonMapper jsonMapper;

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<ApprovedSummary>> approvedOf(Collection<Long> treatmentIds) {
        if (treatmentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ApprovedSummary>> approved = new LinkedHashMap<>();
        for (AiSummary summary : repository.findByTreatmentIdInAndStatusOrderByReviewedAtAscIdAsc(treatmentIds,
                AiSummaryStatus.APPROVED)) {
            approved.computeIfAbsent(summary.getTreatmentId(), id -> new ArrayList<>()).add(approvedOf(summary));
        }
        return approved;
    }

    private ApprovedSummary approvedOf(AiSummary summary) {
        SystemFacts facts = AiSummaryService.factsOf(summary, jsonMapper);
        return new ApprovedSummary(summary.getGeneratedAt(), summary.getGeneratedById(), summary.getReviewedAt(),
                summary.getReviewedById(), summary.getModel(), summary.getSessionsIncluded(),
                summary.getLastSessionSequence(), AiSummaryService.edited(summary, jsonMapper),
                facts == null ? List.of() : facts.describe().stream()
                        .map(line -> new ApprovedSummary.Section(line.get(0), line.get(1))).toList(),
                AiSummaryService.sectionsOf(summary, jsonMapper).sections().stream()
                        .map(section -> new ApprovedSummary.Section(section.title(), section.text())).toList());
    }

}
