package ec.rehabelite.aisummary.domain;

import ec.rehabelite.shared.crypto.EncryptedText;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An AI summary of the sessions of a treatment (HU-16): the sections the model wrote, as JSON, encrypted (MEJ-06), and
 * since MEJ-24 what the system calculated when it was generated. It waits as {@link AiSummaryStatus#PENDING_REVIEW}
 * until a physiotherapist approves it, with the final text, or discards it (HU-17). The treatment and the users are ids
 * of other modules, without a JPA relation. Not versioned with Envers: its changes are in audit_logs.
 */
@Entity
@Table(name = "ai_summaries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiSummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Column(name = "generated_by_id", nullable = false, updatable = false)
    private Long generatedById;

    @Column(name = "reviewed_by_id")
    private Long reviewedById;

    /** The sections the model wrote, as JSON. */
    @Convert(converter = EncryptedText.class)
    @Column(name = "generated_content", nullable = false, updatable = false)
    private String generatedContent;

    /** The sections as the reviewer approved them, as JSON (HU-17). */
    @Convert(converter = EncryptedText.class)
    @Column(name = "final_content")
    private String finalContent;

    /** What the system calculated when it was generated, as JSON (MEJ-24); null in the summaries before V32. */
    @Convert(converter = EncryptedText.class)
    @Column(name = "system_facts", updatable = false)
    private String systemFacts;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiSummaryStatus status;

    @Column(name = "generated_at", nullable = false, updatable = false)
    private Instant generatedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "model", length = 80, updatable = false)
    private String model;

    @Column(name = "sessions_included", updatable = false)
    private Integer sessionsIncluded;

    @Column(name = "last_session_sequence", updatable = false)
    private Integer lastSessionSequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "discard_reason", length = 30)
    private DiscardReason discardReason;

    /**
     * @param content             the sections as JSON
     * @param systemFacts         what the system calculated, as JSON
     * @param model               the model that answered
     * @param sessionsIncluded    how many sessions the input had
     * @param lastSessionSequence the sequence number of the last session of the input
     */
    public static AiSummary pending(Long treatmentId, Long generatedById, String content, String systemFacts,
            String model, int sessionsIncluded, int lastSessionSequence, Instant now) {
        AiSummary summary = new AiSummary();
        summary.treatmentId = treatmentId;
        summary.generatedById = generatedById;
        summary.generatedContent = content;
        summary.systemFacts = systemFacts;
        summary.status = AiSummaryStatus.PENDING_REVIEW;
        summary.generatedAt = now;
        summary.model = model;
        summary.sessionsIncluded = sessionsIncluded;
        summary.lastSessionSequence = lastSessionSequence;
        return summary;
    }

    public boolean isPending() {
        return status == AiSummaryStatus.PENDING_REVIEW;
    }

    /**
     * HU-17 (D108): the reviewer approves the summary with its final sections, edited or not; only an approved summary
     * is part of the clinical record.
     *
     * @param content the final sections as JSON
     * @throws IllegalStateException if it is not pending
     */
    public void approve(Long reviewerId, String content, Instant now) {
        requirePending();
        status = AiSummaryStatus.APPROVED;
        finalContent = content;
        reviewedById = reviewerId;
        reviewedAt = now;
    }

    /**
     * HU-17 (D109): the summary is discarded with a coded reason; it is never shown again, only the audit keeps it.
     *
     * @throws IllegalStateException if it is not pending
     */
    public void discard(Long reviewerId, DiscardReason reason, Instant now) {
        requirePending();
        status = AiSummaryStatus.DISCARDED;
        discardReason = reason;
        reviewedById = reviewerId;
        reviewedAt = now;
    }

    private void requirePending() {
        if (!isPending()) {
            throw new IllegalStateException("Only a pending summary can be reviewed");
        }
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "AiSummary[id=" + id + ", status=" + status + "]";
    }

}
