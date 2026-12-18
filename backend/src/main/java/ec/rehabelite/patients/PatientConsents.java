package ec.rehabelite.patients;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Public API of the consents (MEJ-06) for other modules: the clinical modules check that a patient may receive care,
 * and the portal lets the patient see, accept and revoke them. The patient of the portal is always the one linked to
 * the authenticated account, never an id sent by the client.
 */
public interface PatientConsents {

    String NO_DATA_PROCESSING_CONSENT = "El paciente no tiene un consentimiento vigente para el tratamiento de sus "
            + "datos. Debe aceptarlo con el código o el enlace que recibe en su correo.";
    String PATIENT_BLOCKED = "Los datos del paciente están bloqueados por una solicitud de eliminación.";
    /** MEJ-16: why an appointment cannot be booked for a patient who revoked the DATA_PROCESSING consent. */
    String CONSENT_REVOKED = "El paciente revocó el consentimiento para el tratamiento de sus datos: no se le pueden "
            + "agendar citas.";

    /**
     * Checks that the patient may receive new care: a new clinical record, treatment, session or assessment. Needs a
     * valid DATA_PROCESSING consent (of any version) and a patient not blocked by an erasure request.
     *
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the patient does not exist
     * @throws ec.rehabelite.shared.domain.BusinessRuleException with {@link #NO_DATA_PROCESSING_CONSENT} or
     *         {@link #PATIENT_BLOCKED}
     */
    void checkCareAllowed(Long patientId);

    /**
     * The same check as {@link #checkCareAllowed}, keeping the patient row locked in share mode until the caller's
     * transaction ends (TEC-17). A revocation or an erasure, which lock the row for update, then waits for the caller
     * to commit, and its listeners see what the caller created (an appointment, to cancel it); the other way round, the
     * caller waits for them and sees the revoked consent. Needs an open transaction.
     *
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the patient does not exist
     * @throws ec.rehabelite.shared.domain.BusinessRuleException with {@link #NO_DATA_PROCESSING_CONSENT} or
     *         {@link #PATIENT_BLOCKED}
     */
    void lockCareAllowed(Long patientId);

    /**
     * MEJ-16: checks that an appointment may be booked or rescheduled for the patient, keeping its row locked in share
     * mode like {@link #lockCareAllowed} (TEC-17). A patient whose consent is still pending (never given) may book: it
     * accepts at the desk or from its email before it is attended. Only a revoked DATA_PROCESSING consent or a
     * blocked patient refuses. Needs an open transaction.
     *
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the patient does not exist
     * @throws ec.rehabelite.shared.domain.BusinessRuleException with {@link #CONSENT_REVOKED} or
     *         {@link #PATIENT_BLOCKED}
     */
    void lockBookingAllowed(Long patientId);

    /**
     * MEJ-16: among the patients, those whose DATA_PROCESSING consent is still pending ("Consentimiento pendiente":
     * never given, unlike a revoked one). One statement; an empty collection reads nothing.
     */
    Set<Long> pendingAmong(Collection<Long> patientIds);

    /**
     * Why the patient may not receive care now ({@link #NO_DATA_PROCESSING_CONSENT} or {@link #PATIENT_BLOCKED}), or
     * empty when it may (MEJ-08: a read-only page says why). Unlike {@link #checkCareAllowed} it never throws, so a
     * read in the caller's transaction is not marked for rollback. An unknown patient gives empty.
     */
    Optional<String> careDenial(Long patientId);

    /** The texts of the consents in force, DATA_PROCESSING first. */
    List<LegalText> consentTexts();

    /**
     * The consents of the patient linked to the portal account, one per type.
     *
     * @throws ec.rehabelite.shared.domain.ResourceNotFoundException if the account has no patient
     */
    List<PatientConsentView> ofPortalUser(Long userId);

    /**
     * The patient of the portal account accepts the text in force of a consent (channel PORTAL); an earlier version
     * is replaced. Audited as CREATE PatientConsent.
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException if the version is not the one in force, the consent
     *         is already current or the patient is blocked
     */
    List<PatientConsentView> acceptFromPortal(Long userId, ConsentType type, String version);

    /**
     * The patient of the portal account revokes one of its consents. MEJ-16: also DATA_PROCESSING, which deactivates
     * the portal account, cancels its future appointments (TEC-17) and blocks new care. Audited as STATUS_CHANGE
     * PatientConsent.
     *
     * @throws ec.rehabelite.shared.domain.BusinessRuleException without a valid consent
     */
    List<PatientConsentView> revokeFromPortal(Long userId, ConsentType type);

}
