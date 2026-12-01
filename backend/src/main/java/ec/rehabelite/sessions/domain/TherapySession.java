package ec.rehabelite.sessions.domain;

import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.shared.crypto.EncryptedText;
import ec.rehabelite.shared.domain.BusinessRuleException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.envers.Audited;

/**
 * A therapy session of a treatment (HU-10). The server assigns its sequence number and takes the authenticated
 * physiotherapist as responsible; neither changes afterwards. A session is never deleted: a correction replaces the
 * editable fields and Hibernate Envers keeps every version of the row in therapy_sessions_aud.
 * <p>
 * The treatment and the responsible belong to other modules, so they are referenced by id only.
 */
@Entity
@Table(name = "therapy_sessions")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TherapySession {

    public static final int MIN_PAIN_SCORE = 0;
    public static final int MAX_PAIN_SCORE = 10;
    static final String PAIN_SCORE_OUT_OF_RANGE = "La EVA debe estar entre 0 y 10.";
    static final String PAIN_MAP_ONLY_WHEN_COMPLETED = "El mapa del dolor solo se registra en una sesión realizada.";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "treatment_id", nullable = false, updatable = false)
    private Long treatmentId;

    @Column(name = "responsible_id", nullable = false, updatable = false)
    private Long responsibleId;

    @Column(name = "sequence_number", nullable = false, updatable = false)
    private int sequenceNumber;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Column(name = "session_time", nullable = false)
    private LocalTime sessionTime;

    @Column(name = "session_type", nullable = false, length = 50)
    private String sessionType;

    @Convert(converter = EncryptedText.class)
    @Column(name = "activities_performed", nullable = false)
    private String activitiesPerformed;

    /** Internal note for the physiotherapy team; never shown in the patient portal. */
    @Convert(converter = EncryptedText.class)
    @Column(name = "clinical_observations", nullable = false)
    private String clinicalObservations;

    @Convert(converter = EncryptedText.class)
    @Column(name = "patient_instructions")
    private String patientInstructions;

    /** Visual analogue scale (EVA), 0 to 10; smallint column. */
    @Column(name = "pain_score", nullable = false)
    private short painScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "progress_status", nullable = false, length = 20)
    private ProgressStatus progressStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private SessionStatus status;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** MEJ-09: whether the pain map was recorded; recorded without zones means that nothing hurts. */
    @Column(name = "pain_map_recorded", nullable = false)
    private boolean painMapRecorded;

    /** Loaded for up to 50 sessions at once (the clinical export reads every session of the record). */
    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @BatchSize(size = 50)
    private List<TherapySessionPainZone> painZones = new ArrayList<>();

    /**
     * New session with the given sequence number, registered by (and under the responsibility of) the physiotherapist.
     *
     * @throws BusinessRuleException if the pain score is outside 0–10
     */
    public static TherapySession register(Long treatmentId, int sequenceNumber, Long physiotherapistId,
            TherapySessionData data, Instant now) {
        TherapySession session = new TherapySession();
        session.treatmentId = treatmentId;
        session.sequenceNumber = sequenceNumber;
        session.responsibleId = physiotherapistId;
        session.apply(data);
        session.createdBy = physiotherapistId;
        session.createdAt = now;
        return session;
    }

    /** Whether the user is the physiotherapist who registered the session, the only one who may correct it. */
    public boolean isRegisteredBy(Long userId) {
        return responsibleId.equals(userId);
    }

    /**
     * Replaces the editable fields; the sequence number and the responsible stay. Returns false, changing nothing,
     * when the data is the same as now.
     *
     * @throws BusinessRuleException if the pain score is outside 0–10
     */
    public boolean correct(TherapySessionData data, Long correctedBy, Instant now) {
        if (data().equals(data.normalized())) {
            return false;
        }
        apply(data);
        updatedBy = correctedBy;
        updatedAt = now;
        return true;
    }

    /** The editable fields as they are now. */
    public TherapySessionData data() {
        return new TherapySessionData(sessionDate, sessionTime, sessionType, activitiesPerformed,
                clinicalObservations, patientInstructions, painScore, progressStatus, status, painMap().orElse(null));
    }

    /** The recorded pain map (MEJ-09), or empty when it was not recorded. */
    public Optional<List<PainZone>> painMap() {
        return painMapRecorded ? Optional.of(painZones.stream().map(TherapySessionPainZone::zone).toList())
                : Optional.empty();
    }

    private void apply(TherapySessionData data) {
        if (data.painScore() < MIN_PAIN_SCORE || data.painScore() > MAX_PAIN_SCORE) {
            throw new BusinessRuleException(PAIN_SCORE_OUT_OF_RANGE);
        }
        if (data.painMap() != null && data.status() != SessionStatus.COMPLETED) {
            throw new BusinessRuleException(PAIN_MAP_ONLY_WHEN_COMPLETED);
        }
        TherapySessionData normalized = data.normalized();
        painMapRecorded = normalized.painMap() != null;
        painZones.clear();
        if (painMapRecorded) {
            normalized.painMap().forEach(zone -> painZones.add(new TherapySessionPainZone(this, zone)));
        }
        sessionDate = normalized.sessionDate();
        sessionTime = normalized.sessionTime();
        sessionType = normalized.sessionType();
        activitiesPerformed = normalized.activitiesPerformed();
        clinicalObservations = normalized.clinicalObservations();
        patientInstructions = normalized.patientInstructions();
        painScore = (short) normalized.painScore();
        progressStatus = normalized.progressStatus();
        status = normalized.status();
    }

}
