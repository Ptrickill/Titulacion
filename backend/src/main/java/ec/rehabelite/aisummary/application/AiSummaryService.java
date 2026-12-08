package ec.rehabelite.aisummary.application;

import ec.rehabelite.aisummary.domain.AiSummary;
import ec.rehabelite.aisummary.domain.AiSummaryRepository;
import ec.rehabelite.aisummary.domain.AiSummaryStatus;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUser;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.TreatmentQueryPort;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.sessions.SessionSummary;
import ec.rehabelite.sessions.TherapySessionQueryPort;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ExternalServiceException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI summaries of the sessions of a treatment (HU-16), physiotherapist only. The input is only coded data
 * ({@link SummaryInput}); a summary waits for review (HU-17). Generating reads and audits in one transaction, calls the
 * model outside any transaction (it may take a minute, and no connection waits for it) and saves in another, so a
 * failure of the model saves nothing.
 */
@Service
@RequiredArgsConstructor
public class AiSummaryService {

    public static final String AUDITED_ENTITY = "AiSummary";
    static final String TREATMENT_ENTITY = "Treatment";

    static final String TREATMENT_NOT_FOUND = "El tratamiento no existe.";
    static final String NO_COMPLETED_SESSION = "El tratamiento aún no tiene sesiones realizadas para resumir.";
    static final String PENDING_EXISTS = "Ya hay un resumen pendiente de revisión para este tratamiento. "
            + "Valídelo o descártelo antes de generar otro.";
    static final String UNAVAILABLE = "El asistente de IA no está disponible en este momento. Intente más tarde.";

    private final AiSummaryRepository repository;
    private final SummaryGenerator generator;
    private final TreatmentQueryPort treatmentQueryPort;
    private final TherapySessionQueryPort sessionQueryPort;
    private final PatientConsents patientConsents;
    private final StaffDirectory staffDirectory;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * The summaries of the treatment, the most recent first, without the discarded ones, and whether a new one can be
     * generated. Audits READ AiSummary of each listed summary.
     */
    @Transactional
    public SummariesView list(Long treatmentId) {
        TreatmentSummary treatment = treatment(treatmentId);
        List<AiSummary> summaries = repository.findByTreatmentIdAndStatusNotOrderByGeneratedAtDescIdDesc(treatmentId,
                AiSummaryStatus.DISCARDED);
        List<SessionSummary> sessions = sessionQueryPort.chronological(treatmentId);
        int lastSequence = sessions.stream().mapToInt(SessionSummary::sequenceNumber).max().orElse(0);
        boolean anyCompleted = sessions.stream().anyMatch(SessionSummary::completed);
        String blocked = patientConsents.careDenial(treatment.patientId())
                .orElseGet(() -> summaries.stream().anyMatch(s -> s.getStatus() == AiSummaryStatus.PENDING_REVIEW)
                        ? PENDING_EXISTS : anyCompleted ? null : NO_COMPLETED_SESSION);
        Map<Long, String> names = summaries.isEmpty() ? Map.of()
                : staffDirectory.fullNames(summaries.stream().map(AiSummary::getGeneratedById).distinct().toList());
        if (!summaries.isEmpty()) {
            auditLogService.recordAll(AuditAction.READ, AUDITED_ENTITY, summaries.stream().map(AiSummary::getId)
                    .toList());
        }
        return new SummariesView(generator.available(), blocked, summaries.stream()
                .map(summary -> viewOf(summary, names.get(summary.getGeneratedById()), lastSequence))
                .toList());
    }

    /** Exactly the text that would be sent to the model (D99). Audits READ Treatment. */
    @Transactional
    public SummaryInput input(Long treatmentId) {
        SummaryInput input = inputOf(treatment(treatmentId));
        auditLogService.record(AuditAction.READ, TREATMENT_ENTITY, treatmentId);
        return input;
    }

    /**
     * Asks the model for a summary and saves it as pending review. 404 without the treatment; 422 when the patient
     * cannot receive care, there is a pending summary or no session took place; 503 when the assistant is not
     * available or fails, and then nothing is saved. Audits EXPORT Treatment when the data leaves for the model, and
     * CREATE AiSummary.
     */
    public SummaryView generate(Long treatmentId) {
        CurrentUser user = currentUserProvider.currentUser()
                .orElseThrow(() -> new IllegalStateException("An AI summary needs an authenticated user"));
        SummaryInput input = transactionTemplate.execute(status -> prepare(treatmentId));
        SummaryGenerator.GeneratedSummary generated;
        try {
            generated = generator.generate(input.text());
        } catch (SummaryGenerationException ex) {
            throw new ExternalServiceException(UNAVAILABLE, ex);
        }
        try {
            return transactionTemplate.execute(status -> save(treatmentId, user, input, generated));
        } catch (DataIntegrityViolationException ex) {
            // uq_ai_summaries_pending: another summary of the treatment was saved meanwhile
            throw new BusinessRuleException(PENDING_EXISTS);
        }
    }

    private SummaryInput prepare(Long treatmentId) {
        TreatmentSummary treatment = treatment(treatmentId);
        patientConsents.careDenial(treatment.patientId()).ifPresent(reason -> {
            throw new BusinessRuleException(reason);
        });
        requireNoPending(treatmentId);
        SummaryInput input = inputOf(treatment);
        if (input.completedSessions() == 0) {
            throw new BusinessRuleException(NO_COMPLETED_SESSION);
        }
        if (!generator.available()) {
            throw new ExternalServiceException(UNAVAILABLE, null);
        }
        auditLogService.record(AuditAction.EXPORT, TREATMENT_ENTITY, treatmentId);
        return input;
    }

    private SummaryView save(Long treatmentId, CurrentUser user, SummaryInput input,
            SummaryGenerator.GeneratedSummary generated) {
        requireNoPending(treatmentId);
        AiSummary summary = repository.saveAndFlush(AiSummary.pending(treatmentId, user.id(),
                jsonMapper.writeValueAsString(generated.sections()), generated.model(), input.sessionsIncluded(),
                input.lastSessionSequence(), Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, AUDITED_ENTITY, summary.getId());
        return viewOf(summary, user.fullName(), input.lastSessionSequence());
    }

    private void requireNoPending(Long treatmentId) {
        if (repository.existsByTreatmentIdAndStatus(treatmentId, AiSummaryStatus.PENDING_REVIEW)) {
            throw new BusinessRuleException(PENDING_EXISTS);
        }
    }

    private SummaryInput inputOf(TreatmentSummary treatment) {
        return SummaryInput.of(treatment, treatmentQueryPort.summaryBasis(treatment.id()),
                sessionQueryPort.codedView(treatment.id()));
    }

    private TreatmentSummary treatment(Long treatmentId) {
        return treatmentQueryPort.find(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
    }

    private SummaryView viewOf(AiSummary summary, String generatedByName, int lastSequenceOfTreatment) {
        String content = summary.getFinalContent() != null ? summary.getFinalContent()
                : summary.getGeneratedContent();
        Integer covered = summary.getLastSessionSequence();
        return new SummaryView(summary.getId(), summary.getStatus(), summary.getGeneratedAt(),
                summary.getGeneratedById(), generatedByName, summary.getModel(), summary.getSessionsIncluded(),
                covered, covered != null && lastSequenceOfTreatment > covered,
                jsonMapper.readValue(content, SummarySections.class), summary.getReviewedAt());
    }

    /**
     * @param available        whether the assistant can be used
     * @param generationBlocked why a new summary cannot be generated now, or null
     */
    public record SummariesView(boolean available, String generationBlocked, List<SummaryView> summaries) {
    }

    /**
     * @param lastSessionSequence the most recent session the summary read
     * @param newerSessions       whether the treatment has sessions after it
     * @param sections            the approved sections, or the generated ones while pending
     */
    public record SummaryView(Long id, AiSummaryStatus status, Instant generatedAt, Long generatedById,
            String generatedByName, String model, Integer sessionsIncluded, Integer lastSessionSequence,
            boolean newerSessions, SummarySections sections, Instant reviewedAt) {
    }

}
