package ec.rehabelite.patients.domain;

import ec.rehabelite.patients.ConsentChannel;
import ec.rehabelite.patients.ConsentType;
import jakarta.persistence.Column;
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
 * A consent given by a patient (MEJ-06): its type, the version of the text, how and when it was given and who
 * recorded it. It stays open until it is revoked, or replaced by the acceptance of a newer version of the same text;
 * a patient has at most one open consent per type (uq_patient_consents_current). Never deleted.
 */
@Entity
@Table(name = "patient_consents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PatientConsent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, length = 30)
    private ConsentType type;

    @Column(name = "text_version", nullable = false, length = 30)
    private String textVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConsentChannel channel;

    /** The reception user who recorded a signed consent, or the patient's portal account. */
    @Column(name = "granted_by")
    private Long grantedBy;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    @Column(name = "replaced_at")
    private Instant replacedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private Long revokedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "revocation_channel", length = 20)
    private ConsentChannel revocationChannel;

    /** MEJ-16: the request whose code or link authenticated the patient (EMAIL_CODE, EMAIL_LINK); null otherwise. */
    @Column(name = "consent_request_id")
    private Long consentRequestId;

    /** MEJ-16: why a patient without email signed on paper; null for any other channel and before MEJ-16. */
    @Column(name = "exception_reason", length = 300)
    private String exceptionReason;

    /** MEJ-16: why the reception recorded the revocation of a patient without email; null otherwise. */
    @Column(name = "revocation_reason", length = 300)
    private String revocationReason;

    /** MEJ-16: the legal representative gave it for a patient under 15 (LOPDP art. 21). */
    @Column(name = "given_by_representative", nullable = false)
    private boolean givenByRepresentative;

    /** MEJ-16: who the representative was when it gave the consent, kept even if the representative changes. */
    @Column(name = "representative_label", length = 200)
    private String representativeLabel;

    public static PatientConsent grant(Long patientId, ConsentType type, String textVersion, ConsentChannel channel,
            Long grantedBy, Instant now) {
        return grant(patientId, type, textVersion, channel, grantedBy, now, Authentication.none());
    }

    /**
     * A consent given through a channel, with how the patient was authenticated (MEJ-16): the request of its code or
     * link, or the reason of a signature on paper, and its representative, if it gave it.
     */
    public static PatientConsent grant(Long patientId, ConsentType type, String textVersion, ConsentChannel channel,
            Long grantedBy, Instant now, Authentication authentication) {
        if (channel == ConsentChannel.ERASURE) {
            throw new IllegalArgumentException("A consent is never given by an erasure request");
        }
        PatientConsent consent = new PatientConsent();
        consent.patientId = patientId;
        consent.type = type;
        consent.textVersion = textVersion;
        consent.channel = channel;
        consent.grantedBy = grantedBy;
        consent.grantedAt = now;
        consent.consentRequestId = authentication.consentRequestId();
        consent.exceptionReason = authentication.exceptionReason();
        consent.representativeLabel = authentication.representativeLabel();
        consent.givenByRepresentative = authentication.representativeLabel() != null;
        return consent;
    }

    /**
     * How the patient was authenticated when it gave a consent (MEJ-16).
     *
     * @param consentRequestId the request of the code or link (EMAIL_CODE, EMAIL_LINK)
     * @param exceptionReason why a patient without email signed on paper (PHYSICAL_SIGNATURE)
     * @param representativeLabel who gave it for a patient under 15, or null when the patient gave it
     */
    public record Authentication(Long consentRequestId, String exceptionReason, String representativeLabel) {

        public static Authentication none() {
            return new Authentication(null, null, null);
        }

        /** Never print personal data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Authentication[consentRequestId=" + consentRequestId + "]";
        }

    }

    /** Neither revoked nor replaced: the consent in force for its type. */
    public boolean isOpen() {
        return revokedAt == null && replacedAt == null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    /** The patient accepted a newer version of the same text. */
    public void replace(Instant now) {
        replacedAt = now;
    }

    public void revoke(Long revokedBy, ConsentChannel channel, Instant now) {
        revoke(revokedBy, channel, now, null);
    }

    /** MEJ-16: the reception records the revocation of a patient without email, with its reason. */
    public void revoke(Long revokedBy, ConsentChannel channel, Instant now, String reason) {
        this.revokedAt = now;
        this.revokedBy = revokedBy;
        this.revocationChannel = channel;
        this.revocationReason = reason;
    }

}
