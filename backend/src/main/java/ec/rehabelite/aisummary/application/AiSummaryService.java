package ec.rehabelite.aisummary.application;

import ec.rehabelite.aisummary.domain.AiSummary;
import ec.rehabelite.aisummary.domain.AiSummaryRepository;
import ec.rehabelite.aisummary.domain.AiSummaryStatus;
import ec.rehabelite.aisummary.domain.DiscardReason;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUser;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.TreatmentQueryPort;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.sessions.SessionSummary;
import ec.rehabelite.sessions.TherapySessionQueryPort;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ExternalServiceException;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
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
 * failure of the model saves nothing. Its author approves it, edited or not, and then it is part of the clinical
 * record; its author or the current responsible of the treatment may discard it instead (HU-17).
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
    static final String IN_PROGRESS = "Ya se está generando un resumen de este tratamiento. Espere a que termine.";
    static final String WRONG_SECTIONS = "Envíe cada sección del resumen una sola vez y con su texto.";
    static final String SUMMARY_NOT_FOUND = "El resumen no existe.";
    static final String ONLY_AUTHOR_APPROVES = "Solo el fisioterapeuta que generó el resumen puede validarlo.";
    static final String ONLY_AUTHOR_OR_RESPONSIBLE_DISCARDS = "Solo el fisioterapeuta que generó el resumen o el "
            + "responsable del tratamiento puede descartarlo.";
    static final String NOT_PENDING = "El resumen ya fue revisado: solo se valida o se descarta un resumen pendiente.";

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
     * The treatments whose summary is being written now (MEJ-24). In memory: the clinic runs one instance, and the
     * unique index of the pending summaries backs it.
     */
    private final Set<Long> inProgress = ConcurrentHashMap.newKeySet();

    /**
     * The summaries of the treatment, the most recent first, without the discarded ones, and whether a new one can be
     * generated. Audits READ AiSummary of each listed summary.
     */
    @Transactional
    public SummariesView list(Long treatmentId) {
        // Before the summaries: if it is no longer being written, the list below already has what was saved
        boolean generating = inProgress.contains(treatmentId);
        TreatmentSummary treatment = treatment(treatmentId);
        List<AiSummary> summaries = repository.findByTreatmentIdAndStatusNotOrderByGeneratedAtDescIdDesc(treatmentId,
                AiSummaryStatus.DISCARDED);
        List<SessionSummary> sessions = sessionQueryPort.chronological(treatmentId);
        int lastSequence = sessions.stream().mapToInt(SessionSummary::sequenceNumber).max().orElse(0);
        boolean anyCompleted = sessions.stream().anyMatch(SessionSummary::completed);
        boolean anyPending = summaries.stream().anyMatch(AiSummary::isPending);
        Optional<String> careDenial = patientConsents.careDenial(treatment.patientId());
        String blocked = careDenial.orElseGet(() -> generating ? IN_PROGRESS : anyPending ? PENDING_EXISTS
                : anyCompleted ? null : NO_COMPLETED_SESSION);
        Map<Long, String> names = namesOf(summaries);
        if (!summaries.isEmpty()) {
            auditLogService.recordAll(AuditAction.READ, AUDITED_ENTITY, summaries.stream().map(AiSummary::getId)
                    .toList());
        }
        Reviewer reviewer = new Reviewer(currentUser().id(),
                anyPending ? treatmentQueryPort.currentResponsible(treatmentId).orElse(null) : null,
                careDenial.isEmpty());
        return new SummariesView(generator.available(), generating, blocked, summaries.stream()
                .map(summary -> viewOf(summary, names, lastSequence, reviewer))
                .toList());
    }

    /**
     * HU-17 (D107, D108): the physiotherapist who generated the summary approves it with its final sections, edited or
     * not; from then on it is part of the clinical record. 404 without the summary; 403, audited, for anyone else; 422
     * when it was already reviewed or the patient cannot receive care; 400 unless the texts are exactly the sections of
     * its format (MEJ-24: five in the summaries of HU-16, nine in the new ones). Audits STATUS_CHANGE AiSummary.
     */
    @Transactional
    public SummaryView approve(Long summaryId, List<SectionText> finalTexts) {
        CurrentUser user = currentUser();
        AiSummary summary = lockedSummary(summaryId);
        if (!summary.getGeneratedById().equals(user.id())) {
            throw new ForbiddenOperationException(ONLY_AUTHOR_APPROVES);
        }
        requirePending(summary);
        TreatmentSummary treatment = treatment(summary.getTreatmentId());
        patientConsents.careDenial(treatment.patientId()).ifPresent(reason -> {
            throw new BusinessRuleException(reason);
        });
        Map<String, String> texts = new HashMap<>();
        finalTexts.forEach(section -> texts.put(section.key(), section.text()));
        SummarySections sections = Optional.of(texts).filter(byKey -> byKey.size() == finalTexts.size())
                .flatMap(byKey -> SummarySections.of(sectionsOf(summary, jsonMapper).format(), byKey))
                .orElseThrow(() -> new InvalidRequestException(WRONG_SECTIONS));
        summary.approve(user.id(), sections.toJson(jsonMapper), Instant.now(clock));
        auditLogService.record(AuditAction.STATUS_CHANGE, AUDITED_ENTITY, summary.getId());
        return viewOf(summary, Map.of(user.id(), user.fullName()), lastSequenceOf(summary.getTreatmentId()),
                new Reviewer(user.id(), null, true));
    }

    /**
     * HU-17 (D107, D109, adjustment A): the physiotherapist who generated the summary, or the current responsible of
     * the treatment (so a pending summary is never left without anyone who can close it), discards it with a coded
     * reason. A discarded summary is never shown again: only the audit keeps it. It may be discarded even when the
     * patient can no longer receive care, since it adds nothing to the record. 404 without the summary; 403, audited,
     * for anyone else; 422 when it was already reviewed. Audits STATUS_CHANGE AiSummary.
     */
    @Transactional
    public void discard(Long summaryId, DiscardReason reason) {
        CurrentUser user = currentUser();
        AiSummary summary = lockedSummary(summaryId);
        boolean author = summary.getGeneratedById().equals(user.id());
        if (!author && !treatmentQueryPort.currentResponsible(summary.getTreatmentId())
                .filter(user.id()::equals).isPresent()) {
            throw new ForbiddenOperationException(ONLY_AUTHOR_OR_RESPONSIBLE_DISCARDS);
        }
        requirePending(summary);
        summary.discard(user.id(), reason, Instant.now(clock));
        auditLogService.record(AuditAction.STATUS_CHANGE, AUDITED_ENTITY, summary.getId());
    }

    /** Exactly the text that would be sent to the model (D99). Audits READ Treatment. */
    @Transactional
    public SummaryInput input(Long treatmentId) {
        SummaryInput input = dataOf(treatment(treatmentId)).input();
        auditLogService.record(AuditAction.READ, TREATMENT_ENTITY, treatmentId);
        return input;
    }

    /**
     * Asks the model for a summary and saves it as pending review. 404 without the treatment; 422 when the patient
     * cannot receive care, there is a pending summary, another one is being written (MEJ-24) or no session took place;
     * 503 when the assistant is not
     * available or fails, and then nothing is saved. Audits EXPORT Treatment when the data leaves for the model, and
     * CREATE AiSummary.
     */
    public SummaryView generate(Long treatmentId) {
        CurrentUser user = currentUser();
        if (!inProgress.add(treatmentId)) {
            throw new BusinessRuleException(IN_PROGRESS);
        }
        try {
            return generate(treatmentId, user);
        } finally {
            inProgress.remove(treatmentId);
        }
    }

    private SummaryView generate(Long treatmentId, CurrentUser user) {
        SummaryData data = transactionTemplate.execute(status -> prepare(treatmentId));
        SummaryGenerator.GeneratedSummary generated;
        try {
            generated = generator.generate(data.input().text());
        } catch (SummaryGenerationException ex) {
            throw new ExternalServiceException(UNAVAILABLE, ex);
        }
        try {
            return transactionTemplate.execute(status -> save(treatmentId, user, data, generated));
        } catch (DataIntegrityViolationException ex) {
            // uq_ai_summaries_pending: another summary of the treatment was saved meanwhile
            throw new BusinessRuleException(PENDING_EXISTS);
        }
    }

    private SummaryData prepare(Long treatmentId) {
        TreatmentSummary treatment = treatment(treatmentId);
        patientConsents.careDenial(treatment.patientId()).ifPresent(reason -> {
            throw new BusinessRuleException(reason);
        });
        requireNoPending(treatmentId);
        SummaryData data = dataOf(treatment);
        if (data.input().completedSessions() == 0) {
            throw new BusinessRuleException(NO_COMPLETED_SESSION);
        }
        if (!generator.available()) {
            throw new ExternalServiceException(UNAVAILABLE, null);
        }
        auditLogService.record(AuditAction.EXPORT, TREATMENT_ENTITY, treatmentId);
        return data;
    }

    private SummaryView save(Long treatmentId, CurrentUser user, SummaryData data,
            SummaryGenerator.GeneratedSummary generated) {
        SummaryInput input = data.input();
        requireNoPending(treatmentId);
        AiSummary summary = repository.saveAndFlush(AiSummary.pending(treatmentId, user.id(),
                generated.sections().toJson(jsonMapper), jsonMapper.writeValueAsString(data.facts()),
                generated.model(), input.sessionsIncluded(), input.lastSessionSequence(), Instant.now(clock)));
        auditLogService.record(AuditAction.CREATE, AUDITED_ENTITY, summary.getId());
        return viewOf(summary, Map.of(user.id(), user.fullName()), input.lastSessionSequence(),
                new Reviewer(user.id(), null, true));
    }

    private CurrentUser currentUser() {
        return currentUserProvider.currentUser()
                .orElseThrow(() -> new IllegalStateException("An AI summary needs an authenticated user"));
    }

    private AiSummary lockedSummary(Long summaryId) {
        return repository.findForUpdate(summaryId)
                .orElseThrow(() -> new ResourceNotFoundException(SUMMARY_NOT_FOUND));
    }

    private static void requirePending(AiSummary summary) {
        if (!summary.isPending()) {
            throw new BusinessRuleException(NOT_PENDING);
        }
    }

    private int lastSequenceOf(Long treatmentId) {
        return sessionQueryPort.chronological(treatmentId).stream().mapToInt(SessionSummary::sequenceNumber).max()
                .orElse(0);
    }

    /** The names of who generated and who reviewed the summaries, in one call. */
    private Map<Long, String> namesOf(List<AiSummary> summaries) {
        if (summaries.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = summaries.stream()
                .flatMap(s -> Stream.of(s.getGeneratedById(), s.getReviewedById()))
                .filter(Objects::nonNull).distinct().toList();
        return staffDirectory.fullNames(ids);
    }

    private void requireNoPending(Long treatmentId) {
        if (repository.existsByTreatmentIdAndStatus(treatmentId, AiSummaryStatus.PENDING_REVIEW)) {
            throw new BusinessRuleException(PENDING_EXISTS);
        }
    }

    /** What is sent to the model and what the system calculated at the same moment. */
    private record SummaryData(SummaryInput input, SystemFacts facts) {
    }

    private SummaryData dataOf(TreatmentSummary treatment) {
        TreatmentSummaryBasis basis = treatmentQueryPort.summaryBasis(treatment.id());
        SummaryInput input = SummaryInput.of(treatment, basis,
                treatmentQueryPort.initialPainMap(treatment.id()).orElse(null),
                sessionQueryPort.painMaps(treatment.id()), sessionQueryPort.codedView(treatment.id()));
        return new SummaryData(input, SystemFacts.of(treatment, basis.facts(), input));
    }

    private TreatmentSummary treatment(Long treatmentId) {
        return treatmentQueryPort.find(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
    }

    private SummaryView viewOf(AiSummary summary, Map<Long, String> names, int lastSequenceOfTreatment,
            Reviewer reviewer) {
        Integer covered = summary.getLastSessionSequence();
        boolean author = summary.getGeneratedById().equals(reviewer.userId());
        boolean pending = summary.isPending();
        return new SummaryView(summary.getId(), summary.getStatus(), summary.getGeneratedAt(),
                summary.getGeneratedById(), names.get(summary.getGeneratedById()), summary.getModel(),
                summary.getSessionsIncluded(), covered, covered != null && lastSequenceOfTreatment > covered,
                sectionsOf(summary, jsonMapper), factsOf(summary, jsonMapper), summary.getReviewedAt(),
                summary.getReviewedById(),
                summary.getReviewedById() == null ? null : names.get(summary.getReviewedById()),
                edited(summary, jsonMapper), pending && author && reviewer.careAllowed(),
                pending && (author || reviewer.userId().equals(reviewer.responsibleId())));
    }

    /** The approved sections or, while pending (or in a summary approved before HU-17 without them), the generated. */
    static SummarySections sectionsOf(AiSummary summary, JsonMapper jsonMapper) {
        String content = summary.getFinalContent() != null ? summary.getFinalContent()
                : summary.getGeneratedContent();
        return SummarySections.fromJson(content, jsonMapper);
    }

    /** Whether the reviewer approved the summary with sections different from the ones the model wrote. */
    static boolean edited(AiSummary summary, JsonMapper jsonMapper) {
        return summary.getStatus() == AiSummaryStatus.APPROVED && summary.getFinalContent() != null
                && !SummarySections.fromJson(summary.getFinalContent(), jsonMapper)
                        .equals(SummarySections.fromJson(summary.getGeneratedContent(), jsonMapper));
    }

    /** What the system calculated when it was generated, or null in a summary before MEJ-24. */
    static SystemFacts factsOf(AiSummary summary, JsonMapper jsonMapper) {
        return summary.getSystemFacts() == null ? null
                : jsonMapper.readValue(summary.getSystemFacts(), SystemFacts.class);
    }

    /** The final text of a section, by its key (HU-17). */
    public record SectionText(String key, String text) {

        /** Never print clinical data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "SectionText[key=" + key + "]";
        }
    }

    /**
     * Who is looking at the summaries, to say what each one may do with them.
     *
     * @param responsibleId the current responsible of the treatment, or null when it does not matter
     * @param careAllowed   whether the patient can receive care (approving adds to the clinical record)
     */
    private record Reviewer(Long userId, Long responsibleId, boolean careAllowed) {
    }

    /**
     * @param available        whether the assistant can be used
     * @param generating       whether a summary of the treatment is being written now (MEJ-24)
     * @param generationBlocked why a new summary cannot be generated now, or null
     */
    public record SummariesView(boolean available, boolean generating, String generationBlocked,
            List<SummaryView> summaries) {
    }

    /**
     * @param lastSessionSequence the most recent session the summary read
     * @param newerSessions       whether the treatment has sessions after it
     * @param sections            the approved sections, or the generated ones while pending
     * @param systemFacts         what the system calculated when it was generated, or null before MEJ-24
     * @param reviewedById        who approved it (HU-17), or null while pending
     * @param edited              whether it was approved with sections different from the ones the model wrote
     * @param canApprove          whether the authenticated user may approve it now (its author, while pending)
     * @param canDiscard          whether the authenticated user may discard it now (its author or the current
     *                            responsible of the treatment, while pending)
     */
    public record SummaryView(Long id, AiSummaryStatus status, Instant generatedAt, Long generatedById,
            String generatedByName, String model, Integer sessionsIncluded, Integer lastSessionSequence,
            boolean newerSessions, SummarySections sections, SystemFacts systemFacts, Instant reviewedAt,
            Long reviewedById,
            String reviewedByName, boolean edited, boolean canApprove, boolean canDiscard) {
    }

}
