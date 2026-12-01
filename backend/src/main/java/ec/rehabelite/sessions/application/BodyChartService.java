package ec.rehabelite.sessions.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.clinicalrecords.RecordedPainMap;
import ec.rehabelite.clinicalrecords.TreatmentQueryPort;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.sessions.SessionPainMap;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The evolution of the body chart of a treatment (MEJ-09): the pain map of the initial assessment, read through
 * {@link TreatmentQueryPort}, followed by the one of each session that recorded it. The read is audited as READ of the
 * treatment and needs a fixed number of statements, whatever the number of sessions and zones: the treatment, the
 * initial map, the session maps and the audit entry.
 */
@Service
@RequiredArgsConstructor
public class BodyChartService {

    private static final Logger log = LoggerFactory.getLogger(BodyChartService.class);

    private final TreatmentQueryPort treatmentQuery;
    private final TherapySessionRepository sessionRepository;
    private final AuditLogService auditLogService;

    /**
     * @param initial  the map of the initial assessment, or null when it was not recorded
     * @param sessions the maps of the sessions, in chronological order
     */
    public record BodyChart(TreatmentSummary treatment, RecordedPainMap initial, List<SessionPainMap> sessions) {
    }

    /**
     * The body chart of the treatment and its evolution.
     *
     * @throws ResourceNotFoundException if the treatment does not exist (not audited)
     */
    @Transactional
    public BodyChart evolution(Long treatmentId) {
        TreatmentSummary treatment = treatmentQuery.find(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TherapySessionService.TREATMENT_NOT_FOUND));
        Optional<RecordedPainMap> initial = treatmentQuery.initialPainMap(treatmentId);
        List<SessionPainMap> sessions = sessionRepository.findWithPainMap(treatmentId).stream()
                .map(TherapySessionQueryService::painMapOf)
                .toList();
        auditLogService.record(AuditAction.READ, TherapySessionService.TREATMENT_ENTITY, treatmentId);
        log.debug("Body chart read treatmentId={} sessionMaps={}", treatmentId, sessions.size());
        return new BodyChart(treatment, initial.orElse(null), sessions);
    }

}
