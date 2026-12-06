package ec.rehabelite.sessions.application;

import ec.rehabelite.appointments.AppointmentAttendance;
import ec.rehabelite.appointments.AttendedAppointment;
import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.audit.EntityVersion;
import ec.rehabelite.audit.EntityVersionHistory;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.StaffDirectory;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.SessionCatalog;
import ec.rehabelite.clinicalrecords.TreatmentQueryPort;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.equipment.EquipmentUnitSummary;
import ec.rehabelite.equipment.EquipmentUnits;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.sessions.domain.PainPoint;
import ec.rehabelite.sessions.domain.SessionStatus;
import ec.rehabelite.sessions.domain.SoapDetails;
import ec.rehabelite.sessions.domain.TherapySession;
import ec.rehabelite.sessions.domain.TherapySessionData;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ForbiddenOperationException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Therapy sessions of a treatment (HU-10): registration with a server-assigned sequence number and responsible,
 * correction by the physiotherapist who registered the session, and its versions. Treatments are looked up only
 * through {@link TreatmentQueryPort} and staff accounts through {@link StaffDirectory}.
 * <p>
 * Every operation is audited (HU-18); the reads too, so their methods are transactional without readOnly.
 */
@Service
@RequiredArgsConstructor
public class TherapySessionService {

    public static final String SESSION_ENTITY = "TherapySession";
    static final String TREATMENT_ENTITY = "Treatment";
    static final String TREATMENT_NOT_FOUND = "El tratamiento no existe.";
    static final String SESSION_NOT_FOUND = "La sesión no existe.";
    static final String TREATMENT_NOT_ACTIVE = "Solo se pueden registrar sesiones en un tratamiento activo.";
    static final String TREATMENT_IN_ASSESSMENT = "Complete la valoración (diagnóstico, severidad, plan y mapa del "
            + "dolor) antes de registrar sesiones.";
    static final String DATE_BEFORE_TREATMENT_START =
            "La fecha de la sesión no puede ser anterior al inicio del tratamiento.";
    static final String ONLY_THE_AUTHOR_CORRECTS = "Solo el fisioterapeuta que registró la sesión puede corregirla.";
    static final String INVALID_RANGE = "La fecha inicial no puede ser posterior a la fecha final.";
    static final String APPOINTMENT_HAS_SESSION = "Esa cita ya tiene una sesión registrada.";
    static final String UNIT_NOT_FOUND = "El equipo elegido no existe.";
    static final String UNIT_OF_ANOTHER_TYPE = "%s no es un equipo de %s.";
    static final String CONSENT_REQUIRED = "%s necesita el consentimiento del procedimiento: regístrelo en el plan de "
            + "la valoración antes de aplicarla.";

    private static final Logger log = LoggerFactory.getLogger(TherapySessionService.class);
    private static final Sort BY_SEQUENCE = Sort.by("sequenceNumber");

    private final TherapySessionRepository sessionRepository;
    private final TreatmentQueryPort treatmentQuery;
    private final PatientConsents patientConsents;
    private final StaffDirectory staffDirectory;
    private final CurrentUserProvider currentUserProvider;
    private final AuditLogService auditLogService;
    private final EntityVersionHistory versionHistory;
    private final AppointmentAttendance appointmentAttendance;
    private final EquipmentUnits equipmentUnits;
    private final Clock clock;

    /**
     * A session with the name of its responsible (null if the account no longer exists), its pain map (MEJ-09) and its
     * SOAP details (MEJ-10), read inside the transaction: the zones of the map, empty when nothing hurts, or null when
     * it was not recorded. Since MEJ-12, the labels of the units of equipment used, by id.
     */
    public record NamedSession(TherapySession session, String responsibleName, List<PainZone> painMap,
            SoapDetails soap, Map<Long, String> equipmentLabels) {
    }

    /** A page of sessions with the names of their responsibles. */
    public record SessionPage(Page<TherapySession> sessions, Map<Long, String> userNames) {

        public String nameOf(Long userId) {
            return userNames.get(userId);
        }

    }

    /**
     * The versions of a session (most recent first) with the names of the responsible and the authors, and the pain
     * map of each version (MEJ-09) by revision, read inside the transaction; a version without a map is not a key.
     */
    public record SessionVersions(List<EntityVersion<TherapySession>> versions, Map<Long, String> userNames,
            Map<Long, List<PainZone>> painMaps, Map<Long, SoapDetails> soaps, Map<Long, String> equipmentLabels) {

        public String nameOf(Long userId) {
            return userId == null ? null : userNames.get(userId);
        }

        public List<PainZone> painMapOf(long revision) {
            return painMaps.get(revision);
        }

        /** The SOAP details of the version (MEJ-10). */
        public SoapDetails soapOf(long revision) {
            return soaps.getOrDefault(revision, SoapDetails.NONE);
        }

    }

    /**
     * The timeline of a treatment (HU-11).
     *
     * @param treatment         starting point: start date, initial pain score, planned sessions and diagnosis
     * @param completedSessions COMPLETED sessions of the whole treatment, whatever the filter (progress of the plan)
     * @param sessions          sessions of the range, in chronological order
     * @param painCurve         initial evaluation followed by the COMPLETED sessions of the range
     * @param soaps             MEJ-10: the SOAP details of each session, by id, read inside the transaction
     * @param equipmentLabels   MEJ-12: the labels of the units of equipment used, by id
     */
    public record Timeline(TreatmentSummary treatment, long completedSessions, List<TherapySession> sessions,
            List<PainPoint> painCurve, Map<Long, String> userNames, Map<Long, SoapDetails> soaps,
            Map<Long, String> equipmentLabels) {

        public String nameOf(Long userId) {
            return userNames.get(userId);
        }

        public SoapDetails soapOf(Long sessionId) {
            return soaps.getOrDefault(sessionId, SoapDetails.NONE);
        }

    }

    /**
     * Registers a session on an active treatment. The treatment row stays locked until the transaction ends, so the
     * next sequence number (highest + 1) is never taken twice. The responsible is always the authenticated user.
     *
     * @throws ResourceNotFoundException if the treatment does not exist
     * @throws BusinessRuleException if the treatment is not active, the date is before its start, the pain score is
     *         outside 0–10, or the patient has no valid DATA_PROCESSING consent or is blocked (MEJ-06)
     */
    @Transactional
    public NamedSession register(Long treatmentId, TherapySessionData data) {
        return register(treatmentId, data, null);
    }

    /**
     * Registers a session, from an appointment of "Mi agenda" when {@code appointmentId} is not null (MEJ-10, D61):
     * the appointment must be the physiotherapist's, of the patient of the treatment, and attended or already started
     * (it becomes ATTENDED), without a session yet; the session takes its day and time. An invasive intervention needs
     * the clinical consent of the procedure (D64).
     *
     * @throws ec.rehabelite.shared.domain.ForbiddenOperationException if the appointment is another physiotherapist's
     * @throws BusinessRuleException also if the appointment already has a session, is another patient's, has not
     *         started or was cancelled, or an invasive intervention has no consent
     */
    @Transactional
    public NamedSession register(Long treatmentId, TherapySessionData data, Long appointmentId) {
        TreatmentSummary treatment = treatmentQuery.lockForSessionRegistration(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
        if (treatment.inAssessment()) {
            throw new BusinessRuleException(TREATMENT_IN_ASSESSMENT);
        }
        if (!treatment.active()) {
            throw new BusinessRuleException(TREATMENT_NOT_ACTIVE);
        }
        // MEJ-06: a valid consent to process the data, and a patient not blocked by an erasure request
        patientConsents.checkCareAllowed(treatment.patientId());
        TherapySessionData registered = data;
        if (appointmentId != null) {
            if (sessionRepository.existsByAppointmentId(appointmentId)) {
                throw new BusinessRuleException(APPOINTMENT_HAS_SESSION);
            }
            AttendedAppointment appointment = appointmentAttendance.attendForSession(appointmentId,
                    treatment.patientId());
            registered = data.at(appointment.date(), appointment.start());
        }
        requireNotBeforeStart(treatment, registered);
        requireProcedureConsents(treatmentId, registered);
        requireEquipmentOfItsType(registered.soap());
        Long userId = currentUserId();
        int sequenceNumber = sessionRepository.maxSequenceNumber(treatmentId) + 1;
        TherapySession session = sessionRepository.save(TherapySession.register(treatmentId, sequenceNumber, userId,
                appointmentId, registered, clock.instant()));

        auditLogService.record(AuditAction.CREATE, SESSION_ENTITY, session.getId());
        log.info("Therapy session registered sessionId={} treatmentId={} sequenceNumber={} responsibleId={} "
                + "appointmentId={}", session.getId(), treatmentId, sequenceNumber, userId, appointmentId);
        return named(session);
    }

    /**
     * The sessions of the treatment ordered by sequence number; the read is audited as READ of the treatment.
     *
     * @throws ResourceNotFoundException if the treatment does not exist (not audited)
     */
    @Transactional
    public SessionPage list(Long treatmentId, int page, int size) {
        if (treatmentQuery.find(treatmentId).isEmpty()) {
            throw new ResourceNotFoundException(TREATMENT_NOT_FOUND);
        }
        Page<TherapySession> sessions =
                sessionRepository.findByTreatmentId(treatmentId, PageRequest.of(page, size, BY_SEQUENCE));
        Set<Long> responsibleIds = new HashSet<>();
        sessions.forEach(session -> responsibleIds.add(session.getResponsibleId()));
        Map<Long, String> names = responsibleIds.isEmpty() ? Map.of() : staffDirectory.fullNames(responsibleIds);

        auditLogService.record(AuditAction.READ, TREATMENT_ENTITY, treatmentId);
        return new SessionPage(sessions, names);
    }

    /**
     * The therapy timeline of a treatment (HU-11): its starting point, the sessions in chronological order between
     * two optional days (both included) with the names of their responsibles, and the pain curve. The read is
     * audited as READ of the treatment. A fixed number of statements, whatever the number of sessions: the
     * treatment, the sessions, the completed count, the names in one call and the audit entry.
     *
     * @throws InvalidRequestException if {@code from} is after {@code to} (nothing is read nor audited)
     * @throws ResourceNotFoundException if the treatment does not exist (not audited)
     */
    @Transactional
    public Timeline timeline(Long treatmentId, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRequestException(INVALID_RANGE);
        }
        TreatmentSummary treatment = treatmentQuery.find(treatmentId)
                .orElseThrow(() -> new ResourceNotFoundException(TREATMENT_NOT_FOUND));
        List<TherapySession> sessions = sessionRepository.findTimeline(treatmentId, from, to);
        long completedSessions = sessionRepository.countByTreatmentIdAndStatus(treatmentId, SessionStatus.COMPLETED);
        Set<Long> responsibleIds = new HashSet<>();
        sessions.forEach(session -> responsibleIds.add(session.getResponsibleId()));
        Map<Long, String> names = responsibleIds.isEmpty() ? Map.of() : staffDirectory.fullNames(responsibleIds);

        Map<Long, SoapDetails> soaps = new HashMap<>();
        sessions.forEach(session -> soaps.put(session.getId(), session.soap()));

        auditLogService.record(AuditAction.READ, TREATMENT_ENTITY, treatmentId);
        return new Timeline(treatment, completedSessions, sessions,
                PainPoint.curveOf(treatment.startDate(), treatment.initialPainScore(), sessions), names, soaps,
                equipmentLabels(soaps.values()));
    }

    /**
     * One session; the read is audited as READ.
     *
     * @throws ResourceNotFoundException if the session does not exist (not audited)
     */
    @Transactional
    public NamedSession find(Long sessionId) {
        TherapySession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException(SESSION_NOT_FOUND));
        auditLogService.record(AuditAction.READ, SESSION_ENTITY, sessionId);
        return named(session);
    }

    /**
     * Corrects the editable fields of a session; the sequence number and the responsible stay, and Envers keeps the
     * previous version. Only the physiotherapist who registered the session may correct it, whatever the status of
     * the treatment. The same data changes and audits nothing; a real correction is audited as UPDATE.
     *
     * @throws ResourceNotFoundException if the session does not exist
     * @throws ForbiddenOperationException if the user did not register the session (403, audited as ACCESS_DENIED)
     * @throws BusinessRuleException if the date is before the start of the treatment or the pain score is outside
     *         0–10
     */
    @Transactional
    public NamedSession correct(Long sessionId, TherapySessionData data) {
        TherapySession session = sessionRepository.findForUpdate(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException(SESSION_NOT_FOUND));
        Long userId = currentUserId();
        if (!session.isRegisteredBy(userId)) {
            log.info("Therapy session correction denied sessionId={} userId={}", sessionId, userId);
            throw new ForbiddenOperationException(ONLY_THE_AUTHOR_CORRECTS);
        }
        TreatmentSummary treatment = treatmentQuery.find(session.getTreatmentId())
                .orElseThrow(() -> new IllegalStateException("A therapy session without its treatment"));
        // MEJ-10: a session from an appointment keeps the appointment's day and time
        TherapySessionData corrected = session.getAppointmentId() == null ? data
                : data.at(session.getSessionDate(), session.getSessionTime());
        requireNotBeforeStart(treatment, corrected);
        requireProcedureConsents(session.getTreatmentId(), corrected);
        requireEquipmentOfItsType(corrected.soap());

        if (session.correct(corrected, userId, clock.instant())) {
            auditLogService.record(AuditAction.UPDATE, SESSION_ENTITY, sessionId);
            log.info("Therapy session corrected sessionId={} correctedBy={}", sessionId, userId);
        }
        return named(session);
    }

    /**
     * Every version of the session kept by Envers, most recent first, with who made each one and when; the read is
     * audited as READ of the session.
     *
     * @throws ResourceNotFoundException if the session does not exist (not audited)
     */
    @Transactional
    public SessionVersions versions(Long sessionId) {
        if (!sessionRepository.existsById(sessionId)) {
            throw new ResourceNotFoundException(SESSION_NOT_FOUND);
        }
        List<EntityVersion<TherapySession>> versions =
                versionHistory.versionsOf(TherapySession.class, sessionId).reversed();
        Set<Long> userIds = new HashSet<>();
        versions.forEach(version -> {
            userIds.add(version.entity().getResponsibleId());
            userIds.add(version.changedBy());
        });
        userIds.remove(null);

        Map<Long, List<PainZone>> painMaps = new HashMap<>();
        Map<Long, SoapDetails> soaps = new HashMap<>();
        versions.forEach(version -> {
            version.entity().painMap().ifPresent(zones -> painMaps.put(version.revision(), zones));
            soaps.put(version.revision(), version.entity().soap());
        });

        auditLogService.record(AuditAction.READ, SESSION_ENTITY, sessionId);
        return new SessionVersions(versions, userIds.isEmpty() ? Map.of() : staffDirectory.fullNames(userIds),
                painMaps, soaps, equipmentLabels(soaps.values()));
    }

    private static void requireNotBeforeStart(TreatmentSummary treatment, TherapySessionData data) {
        if (data.sessionDate().isBefore(treatment.startDate())) {
            throw new BusinessRuleException(DATE_BEFORE_TREATMENT_START);
        }
    }

    /**
     * D64: dry needling, or any invasive intervention, only with the clinical consent of the procedure recorded in the
     * plan of the treatment.
     */
    private void requireProcedureConsents(Long treatmentId, TherapySessionData data) {
        List<String> invasive = data.soap().invasiveInterventions();
        if (invasive.isEmpty()) {
            return;
        }
        Set<String> consented = treatmentQuery.consentedInterventions(treatmentId);
        invasive.stream().filter(code -> !consented.contains(code)).findFirst().ifPresent(code -> {
            String label = SessionCatalog.intervention(code).map(SessionCatalog.InterventionEntry::label)
                    .orElse(code);
            throw new BusinessRuleException(CONSENT_REQUIRED.formatted(label));
        });
    }

    /**
     * MEJ-12: the unit of an intervention must exist and be of the type the intervention needs. Only with units, so a
     * session without them reads nothing more.
     */
    private void requireEquipmentOfItsType(SoapDetails soap) {
        for (SoapDetails.AppliedIntervention intervention : soap.interventions()) {
            if (intervention.equipmentUnitId() == null) {
                continue;
            }
            EquipmentUnitSummary unit = equipmentUnits.find(intervention.equipmentUnitId())
                    .orElseThrow(() -> new BusinessRuleException(UNIT_NOT_FOUND));
            if (unit.type() != intervention.equipmentType()) {
                throw new BusinessRuleException(UNIT_OF_ANOTHER_TYPE.formatted(unit.label(),
                        intervention.equipmentType().label().toLowerCase(Locale.ROOT)));
            }
        }
    }

    /** MEJ-12: the labels of the units used in these SOAP details; no statement without units. */
    private Map<Long, String> equipmentLabels(Collection<SoapDetails> soaps) {
        Set<Long> ids = new HashSet<>();
        soaps.forEach(soap -> ids.addAll(soap.equipmentUnitIds()));
        return ids.isEmpty() ? Map.of() : equipmentUnits.labels(ids);
    }

    private NamedSession named(TherapySession session) {
        Long responsibleId = session.getResponsibleId();
        SoapDetails soap = session.soap();
        return new NamedSession(session, staffDirectory.fullNames(Set.of(responsibleId)).get(responsibleId),
                session.painMap().orElse(null), soap, equipmentLabels(List.of(soap)));
    }

    private Long currentUserId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("A therapy session change needs an authenticated user"));
    }

}
